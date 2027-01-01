package lab.grants.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.InstantSource;
import lab.grants.access.Caller;
import lab.grants.rules.Kyiv;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Remembers the last day of everybody who asks in version 1. Who switches it off reads here whom they leave behind. */
@Component
class V1Callers implements HandlerInterceptor, WebMvcConfigurer {
    private final JdbcClient db;
    private final Caller caller;
    private final InstantSource clock;

    V1Callers(JdbcClient db, Caller caller, InstantSource clock) {
        this.db = db;
        this.caller = caller;
        this.clock = clock;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/v1/**");
    }

    /** Writes once a day for each caller, however often they ask. */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        db.sql("""
                        insert into version1_callers as known (caller, last_call_on) values (:caller, :today)
                        on conflict (caller) do update set last_call_on = excluded.last_call_on
                            where known.last_call_on < excluded.last_call_on""")
                .param("caller", caller.name())
                .param("today", Kyiv.dayOf(clock.instant()))
                .update();
        return true;
    }
}
