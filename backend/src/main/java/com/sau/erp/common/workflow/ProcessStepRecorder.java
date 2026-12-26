package com.sau.erp.common.workflow;

import com.sau.erp.user.service.CurrentUserService;
import org.jbpm.workflow.instance.node.HumanTaskNodeInstance;
import org.kie.api.event.process.ProcessNodeLeftEvent;
import org.kie.api.event.process.ProcessNodeTriggeredEvent;
import org.kie.kogito.internal.process.event.DefaultKogitoProcessEventListener;
import org.kie.kogito.internal.process.runtime.KogitoProcessInstance;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

/**
 * jBPM süreçlerinde her kullanıcı adımının başladığı ve bittiği anı {@code process_step} tablosuna yazar (AKS-03).
 * Motor biten süreci siler, bu kayıt kalır. İşi yapan transaction içinde çalışır; işlem geri alınırsa kayıt da geri alınır.
 */
@Component
public class ProcessStepRecorder extends DefaultKogitoProcessEventListener {

    /** Şemalarda kullanıcının kararını taşıyan süreç değişkeni. */
    public static final String DECISION = "karar";

    private final JdbcTemplate jdbc;
    private final CurrentUserService currentUser;

    public ProcessStepRecorder(JdbcTemplate jdbc, CurrentUserService currentUser) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
    }

    @Override
    public void afterNodeTriggered(ProcessNodeTriggeredEvent event) {
        if (event.getNodeInstance() instanceof HumanTaskNodeInstance node) {
            jdbc.update("insert into process_step (process_instance_id, process_id, node_id, name, role) values (?, ?, ?, ?, ?)",
                    instanceId(event.getProcessInstance()), event.getProcessInstance().getProcessId(), nodeId(node),
                    displayName(node), node.getWorkItem().getParameter("GroupId"));
        }
    }

    @Override
    public void beforeNodeLeft(ProcessNodeLeftEvent event) {
        if (event.getNodeInstance() instanceof HumanTaskNodeInstance node) {
            jdbc.update("update process_step set completed_at = clock_timestamp(), completed_by = ?, result = ? "
                            + "where process_instance_id = ? and node_id = ? and completed_at is null",
                    currentUser.currentUserId(), node.getWorkItem().getResults().get(DECISION),
                    instanceId(event.getProcessInstance()), nodeId(node));
        }
    }

    public List<ProcessStepDto> steps(String processInstanceId) {
        return jdbc.query("select s.node_id, s.name, s.role, s.entered_at, s.completed_at, u.full_name, s.result "
                        + "from process_step s left join app_user u on u.id = s.completed_by "
                        + "where s.process_instance_id = ? order by s.id", (rs, i) -> new ProcessStepDto(rs.getString("node_id"),
                        rs.getString("name"), rs.getString("role"), instant(rs, "entered_at"), instant(rs, "completed_at"),
                        rs.getString("full_name"), rs.getString("result")), processInstanceId);
    }

    /** jBPM'den önce açılmış belgenin geçmiş adımını gerçek kişi ve zamanıyla düzeltir. */
    public void correctHistory(String processInstanceId, String nodeId, Instant enteredAt, Instant completedAt, Long completedBy) {
        jdbc.update("update process_step set entered_at = ?, completed_at = ?, completed_by = ? "
                        + "where process_instance_id = ? and node_id = ?", timestamp(enteredAt), timestamp(completedAt),
                completedBy, processInstanceId, nodeId);
    }

    private static String instanceId(org.kie.api.runtime.process.ProcessInstance instance) {
        return ((KogitoProcessInstance) instance).getStringId();
    }

    /** Ekranda görünen Türkçe ad şemada Comment alanındadır; görev adı Türkçe karakter içeremez. */
    private static Object displayName(HumanTaskNodeInstance node) {
        Object label = node.getWorkItem().getParameter("Comment");
        return label == null ? node.getNodeName() : label;
    }

    private static String nodeId(HumanTaskNodeInstance node) {
        return node.getNodeDefinitionId();
    }

    private static Timestamp timestamp(Instant t) {
        return t == null ? null : Timestamp.from(t);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
