package com.sau.erp.common.logging;

import org.apache.logging.log4j.ThreadContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RequestContextTest {

    @AfterEach
    void clear() {
        ThreadContext.clearMap();
    }

    @Test
    void trace_id_varsa_denetim_izi_trace_iddir() {
        ThreadContext.put(RequestContext.REQUEST_ID, "3f1c9a2e-7b1d-4c55-9a0e-1f2b3c4d5e6f");
        ThreadContext.put(RequestContext.TRACE_ID, "4bf92f3577b34da6a3ce929d0e0e4736");
        assertThat(RequestContext.traceOrRequestId()).isEqualTo("4bf92f3577b34da6a3ce929d0e0e4736");
    }

    @Test
    void trace_yoksa_tiresiz_request_id_kullanilir() {
        ThreadContext.put(RequestContext.REQUEST_ID, "3f1c9a2e-7b1d-4c55-9a0e-1f2b3c4d5e6f");
        assertThat(RequestContext.traceOrRequestId()).isEqualTo("3f1c9a2e7b1d4c559a0e1f2b3c4d5e6f").hasSize(32);
    }

    @Test
    void hicbiri_yoksa_null() {
        assertThat(RequestContext.traceOrRequestId()).isNull();
    }
}
