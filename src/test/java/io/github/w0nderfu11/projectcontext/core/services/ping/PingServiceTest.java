package io.github.w0nderfu11.projectcontext.core.services.ping;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PingServiceTest {
    @Test
    void shouldReturnPingResponse() {
        PingService service = new PingService();
        String response = service.ping();

        assertEquals("hello from Project Context", response);
    }
}
