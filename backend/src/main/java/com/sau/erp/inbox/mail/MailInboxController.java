package com.sau.erp.inbox.mail;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.api.PageResponse;
import com.sau.erp.inbox.dto.InboxDetailDto;
import com.sau.erp.inbox.dto.ManualInboxRequest;
import com.sau.erp.inbox.mail.MailInboxDtos.FetchResult;
import com.sau.erp.inbox.mail.MailInboxDtos.MailFileDto;
import com.sau.erp.inbox.mail.MailInboxDtos.MailStateDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** E-postayla gelen fatura ekleri (EPS-04). Muhasebe karar verir, yönetici görür. */
@RestController
@RequestMapping("/api/v1/inbox-mail")
@Tag(name = "Postadan Gelenler", description = "Fatura posta kutusundan alınan XML ve PDF ekleri")
public class MailInboxController {

    private static final String READERS = "hasAnyRole('MUHASEBE','YONETICI')";
    private static final String CLERK = "hasRole('MUHASEBE')";

    private final MailInboxQueryService queries;
    private final MailIntakeService intake;
    private final MailInboxReader reader;

    public MailInboxController(MailInboxQueryService queries, MailIntakeService intake, MailInboxReader reader) {
        this.queries = queries;
        this.intake = intake;
        this.reader = reader;
    }

    @GetMapping
    @PreAuthorize(READERS)
    @Operation(summary = "E-posta ekleri (varsayılan: işlem bekleyenler)")
    public ApiResponse<PageResponse<MailFileDto>> list(@RequestParam(defaultValue = "true") boolean openOnly,
                                                       @RequestParam(defaultValue = "0") int page,
                                                       @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(queries.list(openOnly, page, size));
    }

    @GetMapping("/state")
    @PreAuthorize(READERS)
    @Operation(summary = "Posta kutusu tanımlı mı, en son ne zaman okundu, hata var mı")
    public ApiResponse<MailStateDto> state() {
        return ApiResponse.ok(queries.state());
    }

    @GetMapping("/{id}")
    @PreAuthorize(READERS)
    public ApiResponse<MailFileDto> get(@PathVariable long id) {
        return ApiResponse.ok(queries.get(id));
    }

    @PostMapping("/fetch")
    @PreAuthorize(CLERK)
    @Operation(summary = "Posta kutusunu şimdi oku")
    public ApiResponse<FetchResult> fetch() {
        return ApiResponse.ok(reader.fetch());
    }

    @PostMapping("/{id}/release")
    @PreAuthorize(CLERK)
    @Operation(summary = "Karantinadaki eki işle: gönderen tanındı")
    public ApiResponse<MailFileDto> release(@PathVariable long id) {
        intake.release(id);
        return ApiResponse.ok(queries.get(id));
    }

    @PostMapping("/{id}/dismiss")
    @PreAuthorize(CLERK)
    @Operation(summary = "Ek fatura değil: listeden kaldır (dosya saklanır)")
    public ApiResponse<MailFileDto> dismiss(@PathVariable long id) {
        intake.dismiss(id);
        return ApiResponse.ok(queries.get(id));
    }

    @PostMapping("/{id}/complete")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CLERK)
    @Operation(summary = "PDF'in bilgilerini girerek gelen kutusuna al")
    public ApiResponse<InboxDetailDto> complete(@PathVariable long id, @Valid @RequestBody ManualInboxRequest request) {
        return ApiResponse.ok(intake.complete(id, request));
    }
}
