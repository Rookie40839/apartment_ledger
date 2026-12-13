package com.apartmentledger.config;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AppVersionControllerTest {

    @Test
    void returnsTheConfiguredVersionPolicy() {
        AppVersionController controller = new AppVersionController();
        ReflectionTestUtils.setField(controller, "minSupportedVersion", "1.2.0");
        ReflectionTestUtils.setField(controller, "latestVersion", "1.4.0");
        ReflectionTestUtils.setField(controller, "updateUrl", "https://play.google.com/store/apps/details?id=x");

        ResponseEntity<Map<String, String>> res = controller.versionCheck();

        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertEquals(Map.of(
                "minSupportedVersion", "1.2.0",
                "latestVersion", "1.4.0",
                "updateUrl", "https://play.google.com/store/apps/details?id=x"
        ), res.getBody());
    }
}
