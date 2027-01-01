package lab.grants.web;

import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import lab.grants.rules.Kyiv;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/** Says in every answer of version 1, errors too, until when it works and where version 2 has the same. */
@Configuration(proxyBeanMethods = false)
class V1Ending {
    /** From this day the programme gives what version 1 has no words for. */
    private static final LocalDate DEPRECATED_ON = LocalDate.of(2027, 3, 1);

    /** Agreed with those who write the programs: INT-9.7. */
    private static final LocalDate ENDS_ON = LocalDate.of(2027, 10, 1);

    @Bean
    FilterRegistrationBean<Filter> endOfVersion1() {
        String deprecation = "@" + Kyiv.startOf(DEPRECATED_ON).getEpochSecond();
        String sunset = DateTimeFormatter.RFC_1123_DATE_TIME.format(
                Kyiv.startOf(ENDS_ON).atOffset(ZoneOffset.UTC));
        FilterRegistrationBean<Filter> filter = new FilterRegistrationBean<>((request, response, chain) -> {
            String successor = ((HttpServletRequest) request).getRequestURI().replaceFirst("^/api/v1/", "/api/v2/");
            HttpServletResponse answer = (HttpServletResponse) response;
            answer.setHeader("Deprecation", deprecation);
            answer.setHeader("Sunset", sunset);
            answer.setHeader("Link", "<%s>; rel=\"successor-version\"".formatted(successor));
            chain.doFilter(request, response);
        });
        filter.addUrlPatterns("/api/v1/*");
        // Before the one that asks who is there: a request without a token gets the headers, too.
        filter.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return filter;
    }
}
