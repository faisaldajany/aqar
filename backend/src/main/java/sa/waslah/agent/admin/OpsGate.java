package sa.waslah.agent.admin;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * The one door to the operator console: every address under it asks {@link OpsAuth} before its code runs, so a new page
 * is closed until the caller is let in, with nothing to remember when writing it. Only signing in and out are open.
 */
@Configuration
class OpsGate implements WebMvcConfigurer {

    static final String[] CLOSED = {"/api/ops/**", "/admin/offices", "/admin/offices/**", "/admin/support"};
    static final String[] OPEN = {"/api/ops/login", "/api/ops/logout"};

    private final OpsAuth ops;

    OpsGate(OpsAuth ops) {
        this.ops = ops;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                ops.require(request);
                return true;
            }
        }).addPathPatterns(CLOSED).excludePathPatterns(OPEN);
    }
}
