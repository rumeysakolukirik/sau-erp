package com.sau.erp.user;

import com.jayway.jsonpath.JsonPath;
import com.sau.erp.support.IntegrationTestBase;
import com.sau.erp.user.repository.AppUserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Kimliği değişen kullanıcı ve şube çalışanının dosya yetkisi. */
class UserIdentityIntegrationTest extends IntegrationTestBase {

    private static final RequestPostProcessor YONETICI = user("kml-yonetici", "YONETICI");
    private static final RequestPostProcessor MUHASEBE = user("kml-muhasebe", "MUHASEBE");
    private static final RequestPostProcessor DEPO = user("kml-depo", "DEPO");

    @Autowired AppUserRepository repository;

    /** Aynı kullanıcı adı, verilen Keycloak kimliği. */
    private static RequestPostProcessor depoUser(String username, UUID keycloakId) {
        return jwt()
                .jwt(j -> j.subject(keycloakId.toString()).claim("preferred_username", username).claim("name", username))
                .authorities(new SimpleGrantedAuthority("ROLE_DEPO"));
    }

    private ResultActions send(MockHttpServletRequestBuilder request, RequestPostProcessor who, Map<String, Object> body)
            throws Exception {
        return mvc.perform(request.with(who).contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private static long id(ResultActions result) throws Exception {
        String body = result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(result.andReturn().getResponse().getStatus()).as(body).isLessThan(300);
        return ((Number) JsonPath.read(body, "$.data.id")).longValue();
    }

    /** Yeni bir şube açar ve kullanıcıyı ona atar; şubenin kimliğini döner. */
    private long assignToNewBranch(RequestPostProcessor who, String code) throws Exception {
        long region = id(send(post("/api/v1/regions"), YONETICI, Map.of("code", code + "-R", "name", "Bölge " + code)));
        long branch = id(send(post("/api/v1/warehouses"), DEPO, Map.of("code", code + "-S", "name", "Şube " + code,
                "kind", "BRANCH", "regionId", region)));
        long userId = id(mvc.perform(get("/api/v1/me").with(who)));
        send(put("/api/v1/regions/users/" + userId), YONETICI, Map.of("warehouseId", branch)).andExpect(status().isOk());
        return branch;
    }

    @Test
    void keycloak_yeniden_kurulunca_kullanici_ayni_kayitla_girer_ve_sube_siniri_korunur() throws Exception {
        String username = "kml-tasinan";
        RequestPostProcessor before = depoUser(username, UUID.randomUUID());
        long branch = assignToNewBranch(before, "KML1");
        long userId = id(mvc.perform(get("/api/v1/me").with(before)));

        UUID newId = UUID.randomUUID();
        RequestPostProcessor after = depoUser(username, newId);

        // /me henüz çağrılmadan da yalnızca kendi şubesini görür
        mvc.perform(get("/api/v1/warehouses").with(after))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].id").value(branch));

        mvc.perform(get("/api/v1/me").with(after))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(userId))
                .andExpect(jsonPath("$.data.warehouseId").value(branch));
        assertThat(repository.findByKeycloakId(newId).orElseThrow().getId()).isEqualTo(userId);
    }

    @Test
    void sube_calisani_gelen_fatura_dosyasini_indiremez_merkez_deposu_indirir() throws Exception {
        RequestPostProcessor branchUser = depoUser("kml-sube", UUID.randomUUID());
        assignToNewBranch(branchUser, "KML2");
        long file = id(mvc.perform(multipart("/api/v1/attachments")
                .file(new MockMultipartFile("file", "tedarikci.pdf", "application/pdf",
                        "%PDF-1.4 kimlik testi".getBytes(StandardCharsets.UTF_8)))
                .with(MUHASEBE)));

        mvc.perform(get("/api/v1/inbox").with(branchUser)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/attachments/" + file).with(branchUser)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/attachments/" + file).with(DEPO)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/attachments/" + file).with(MUHASEBE)).andExpect(status().isOk());
    }
}
