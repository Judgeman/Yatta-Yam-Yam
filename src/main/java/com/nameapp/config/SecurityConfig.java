package com.nameapp.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.util.matcher.AndRequestMatcher;
import org.springframework.security.web.util.matcher.MediaTypeRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.util.StringUtils;

import java.util.Set;
import java.util.regex.Pattern;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    /**
     * The remember-me key used when YATTA_YAM_YAM_REMEMBER_ME_KEY is not set. It is in the
     * public repository, so it is no secret; it stays only so that existing cookies remain
     * valid until a key of your own is set.
     */
    private static final String FALLBACK_REMEMBER_ME_KEY = "someSecretKey#1!89_:;";

    /** A password that already names its encoding, e.g. "{bcrypt}$2a$10$...", is stored as it is. */
    private static final Pattern ENCODED_PASSWORD = Pattern.compile("^\\{.+}.*$");

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http,
                                           @Value("${yatta.remember-me.key:}") String rememberMeKey) throws Exception {
        http
                // No CSRF check on the login form: the token lives in the server-side session,
                // so a login page that outlived its session (timeout, restart, restored tab)
                // was rejected silently and sent people back to /login. With a single shared
                // account, login CSRF gives an attacker nothing; all other forms stay protected.
                .csrf(csrf -> csrf.ignoringRequestMatchers("/login"))
                .authorizeHttpRequests(auth -> auth
                        // /error is public so a failed request (e.g. a missing file) shows the error
                        // page instead of being remembered as the page to open after the password.
                        .requestMatchers("/css/**", "/js/**", "/images/**", "/uploads/**", "/version", "/error").permitAll()
                        .anyRequest().authenticated()
                )
                // Only page visits are remembered as the target after the password.
                .requestCache(cache -> cache.requestCache(pageVisitRequestCache()))
                .formLogin(form -> form
                        .loginPage("/login")
                        .defaultSuccessUrl("/", false)
                        .permitAll()
                )
                .logout(logout -> logout
                        .logoutSuccessUrl("/login?logout")
                        .permitAll()
                )
                .rememberMe(remember -> remember
                        .key(rememberMeKey(rememberMeKey))
                        .tokenValiditySeconds(365 * 24 * 60 * 60) // one year
                );
        return http.build();
    }

    /**
     * The key that signs remember-me cookies, from YATTA_YAM_YAM_REMEMBER_ME_KEY. A cookie is
     * signed with username, expiry, stored password and this key; with a secret key, a stolen
     * cookie no longer lets anyone guess the shared password offline. A new key ends all
     * remember-me logins.
     */
    private static String rememberMeKey(String configured) {
        if (StringUtils.hasText(configured)) {
            return configured;
        }
        log.warn("YATTA_YAM_YAM_REMEMBER_ME_KEY is not set: remember-me cookies are signed with the built-in key, "
                + "which is public. Set a random secret (e.g. openssl rand -base64 32).");
        return FALLBACK_REMEMBER_ME_KEY;
    }

    /**
     * The shared account from spring.security.user.* (name "yatta", password from
     * YATTA_YAM_YAM_PASSWORD), stored as "{noop}password" just as Spring Boot would.
     *
     * A remember-me cookie is signed with username, expiry, the stored password and the key,
     * so the stored password must be the same after a restart. Spring Boot's own user store
     * (an InMemoryUserDetailsManager) is also a UserDetailsPasswordService, so on the first
     * login after each start Spring Security replaced "{noop}password" with a bcrypt hash
     * with a random salt. Every cookie was signed with that hash, and after a restart none
     * matched any more. Publishing only loadUserByUsername as the bean leaves Spring Security
     * no UserDetailsPasswordService, so the password is never rewritten. A new
     * YATTA_YAM_YAM_PASSWORD still changes the stored password and ends all remember-me logins.
     */
    @Bean
    public UserDetailsService userDetailsService(SecurityProperties securityProperties) {
        SecurityProperties.User account = securityProperties.getUser();
        String password = account.getPassword();
        InMemoryUserDetailsManager users = new InMemoryUserDetailsManager(User.withUsername(account.getName())
                .password(ENCODED_PASSWORD.matcher(password).matches() ? password : "{noop}" + password)
                .roles(account.getRoles().toArray(new String[0]))
                .build());
        // The manager hands out a copy of the user on every call, so erasing the credentials
        // after a login never clears the stored password.
        return users::loadUserByUsername;
    }

    /**
     * Before the password is entered, Spring Security stores the last protected request in
     * the session and redirects there after the login. By default that is any GET request,
     * so whatever the browser fetched in the background last (/apple-touch-icon.png,
     * /robots.txt, Chrome's /.well-known/appspecific/com.chrome.devtools.json, ...) replaced
     * the page someone actually wanted, and the login ended on a 404 page. Now only requests
     * that ask for an HTML page are stored: a browser sends "Accept: text/html" when it opens
     * a page, but not for icons, images, scripts or fetch calls (a bare "accept anything"
     * wildcard does not count).
     */
    private static HttpSessionRequestCache pageVisitRequestCache() {
        MediaTypeRequestMatcher acceptsHtml = new MediaTypeRequestMatcher(MediaType.TEXT_HTML);
        acceptsHtml.setIgnoredMediaTypes(Set.of(MediaType.ALL));

        RequestMatcher isGet = request -> "GET".equals(request.getMethod());
        RequestMatcher notXhr = request -> !"XMLHttpRequest".equals(request.getHeader("X-Requested-With"));

        HttpSessionRequestCache requestCache = new HttpSessionRequestCache();
        requestCache.setRequestMatcher(new AndRequestMatcher(isGet, acceptsHtml, notXhr));
        return requestCache;
    }
}
