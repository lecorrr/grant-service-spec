package lab.grants.web;

import lab.grants.api.model.Problem;
import lab.grants.api.model.Problem.CodeEnum;
import lab.grants.cases.CaseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Every error leaves the service from here, as RFC 9457 and with a code of the contract. */
@RestControllerAdvice
class Problems {
    private static final Logger LOG = LoggerFactory.getLogger(Problems.class);

    @ExceptionHandler
    ResponseEntity<Problem> turnedDown(CaseException e) {
        return switch (e) {
            case CaseException.NotFound notFound -> noSuchApplication();
            case CaseException.ActiveApplicationExists active ->
                answer(
                        HttpStatus.CONFLICT,
                        CodeEnum.ACTIVE_APPLICATION_EXISTS,
                        "Ваше ОСББ уже має чинну заяву %s. Нову можна подати після відмови або закриття."
                                .formatted(active.number()));
            case CaseException.SubmissionKeyReused reused ->
                answer(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        CodeEnum.IDEMPOTENCY_KEY_REUSED,
                        "Цей ключ уже використано для іншої заяви. Для нової заяви потрібен новий ключ.");
        };
    }

    @ExceptionHandler
    ResponseEntity<Problem> unauthenticated(AuthenticationException e) {
        return builder(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .body(problem(HttpStatus.UNAUTHORIZED, CodeEnum.UNAUTHENTICATED, "Увійдіть, щоб продовжити."));
    }

    @ExceptionHandler
    ResponseEntity<Problem> forbidden(AccessDeniedException e) {
        return answer(HttpStatus.FORBIDDEN, CodeEnum.FORBIDDEN, "Ця дія вам недоступна.");
    }

    /** Spring's own refusals keep their status. The rest is a fault of the service, and only its log says what. */
    @ExceptionHandler
    ResponseEntity<Problem> other(Exception e) {
        if (e instanceof ErrorResponse refusal && refusal.getStatusCode().is4xxClientError()) {
            return answer(refusal.getStatusCode(), CodeEnum.MALFORMED_REQUEST, "Такий запит сервіс не приймає.");
        }
        LOG.error("A request failed", e);
        return answer(
                HttpStatus.INTERNAL_SERVER_ERROR,
                CodeEnum.INTERNAL_ERROR,
                "Сталася помилка сервісу. Спробуйте ще раз трохи пізніше.");
    }

    private static ResponseEntity<Problem> noSuchApplication() {
        return answer(HttpStatus.NOT_FOUND, CodeEnum.APPLICATION_NOT_FOUND, "Такої заяви немає.");
    }

    private static ResponseEntity<Problem> answer(HttpStatusCode status, CodeEnum code, String detail) {
        return builder(status).body(problem(status, code, detail));
    }

    private static ResponseEntity.BodyBuilder builder(HttpStatusCode status) {
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    private static Problem problem(HttpStatusCode status, CodeEnum code, String detail) {
        String title = HttpStatus.valueOf(status.value()).getReasonPhrase();
        return new Problem("about:blank", title, status.value(), code, detail);
    }
}
