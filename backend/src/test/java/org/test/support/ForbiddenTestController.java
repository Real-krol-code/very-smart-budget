package org.test.support;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Тестовый endpoint, который бросает AccessDeniedException, чтобы проверить
 * настроенный в SecurityConfig accessDeniedHandler.
 */
@RestController
public class ForbiddenTestController {

    @GetMapping("/v1/test/forbidden")
    public void forbidden() {
        throw new AccessDeniedException("denied");
    }
}
