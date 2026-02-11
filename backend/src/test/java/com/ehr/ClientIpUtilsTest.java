package com.ehr;

import com.ehr.util.ClientIpUtils;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class ClientIpUtilsTest {

    @Test
    void trustForwardedHeaders_prefers_x_forwarded_for_first_ip() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("10.0.0.1");
        req.addHeader("X-Forwarded-For", "1.1.1.1, 2.2.2.2");

        assertThat(ClientIpUtils.resolve(req, true)).isEqualTo("1.1.1.1");
    }

    @Test
    void trustForwardedHeaders_falls_back_to_x_real_ip() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("10.0.0.1");
        req.addHeader("X-Real-IP", "3.3.3.3");

        assertThat(ClientIpUtils.resolve(req, true)).isEqualTo("3.3.3.3");
    }

    @Test
    void not_trusting_forwarded_headers_uses_remote_addr() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("10.0.0.1");
        req.addHeader("X-Forwarded-For", "1.1.1.1, 2.2.2.2");
        req.addHeader("X-Real-IP", "3.3.3.3");

        assertThat(ClientIpUtils.resolve(req, false)).isEqualTo("10.0.0.1");
    }
}

