package com.nameapp.config;

import jakarta.servlet.Filter;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.WebMvcAutoConfiguration;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.security.core.userdetails.UserDetailsPasswordService;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;

import java.security.Principal;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Remember-me cookies must survive a restart: each test starts the security setup once to log
 * in and then a second time, as after a restart, to open a page with only the cookie.
 */
class SecurityConfigRememberMeTest {

    private final WebApplicationContextRunner app = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(WebMvcAutoConfiguration.class,
                    SecurityAutoConfiguration.class, UserDetailsServiceAutoConfiguration.class))
            .withUserConfiguration(SecurityConfig.class, WhoAmI.class)
            .withPropertyValues("spring.security.user.name=yatta");

    @Test
    void rememberMeCookieStillWorksAfterRestart() {
        Cookie cookie = logInWithRememberMe("secret");

        run("secret", mvc -> mvc.perform(get("/whoami").cookie(cookie).accept("text/html"))
                .andExpect(status().isOk())
                .andExpect(content().string("yatta")));
    }

    @Test
    void newPasswordEndsRememberMeLogins() {
        Cookie cookie = logInWithRememberMe("secret");

        run("changed", mvc -> mvc.perform(get("/whoami").cookie(cookie).accept("text/html"))
                .andExpect(redirectedUrl("http://localhost/login")));
    }

    @Test
    void passwordIsNeverRewrittenAfterLogin() {
        app.withPropertyValues("spring.security.user.password=secret").run(context -> {
            assertTrue(context.getBeansOfType(UserDetailsPasswordService.class).isEmpty(),
                    "a UserDetailsPasswordService lets Spring Security rewrite the stored password on login");
            MockMvc mvc = mockMvc(context);
            // A second login only works if the first one did not erase the stored password.
            logIn(mvc, "secret");
            logIn(mvc, "secret");
            mvc.perform(post("/login").param("username", "yatta").param("password", "wrong"))
                    .andExpect(redirectedUrl("/login?error"));
        });
    }

    private Cookie logInWithRememberMe(String password) {
        AtomicReference<Cookie> cookie = new AtomicReference<>();
        run(password, mvc -> {
            cookie.set(logIn(mvc, password));
            // Sanity check: within the same run the cookie works.
            mvc.perform(get("/whoami").cookie(cookie.get()).accept("text/html"))
                    .andExpect(status().isOk());
        });
        return cookie.get();
    }

    private static Cookie logIn(MockMvc mvc, String password) throws Exception {
        Cookie cookie = mvc.perform(post("/login")
                        .param("username", "yatta")
                        .param("password", password)
                        .param("remember-me", "true"))
                .andExpect(redirectedUrl("/"))
                .andReturn().getResponse().getCookie("remember-me");
        assertNotNull(cookie, "no remember-me cookie after login");
        return cookie;
    }

    private void run(String password, MvcCheck check) {
        app.withPropertyValues("spring.security.user.password=" + password)
                .run(context -> check.accept(mockMvc(context)));
    }

    private static MockMvc mockMvc(WebApplicationContext context) {
        return MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
    }

    private interface MvcCheck {
        void accept(MockMvc mvc) throws Exception;
    }

    /** A protected page that shows who is logged in. */
    @RestController
    static class WhoAmI {
        @GetMapping("/whoami")
        String whoAmI(Principal principal) {
            return principal.getName();
        }
    }
}
