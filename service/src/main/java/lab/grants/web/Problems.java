package lab.grants.web;

import java.util.List;
import java.util.stream.Collectors;
import lab.grants.api.model.FieldError;
import lab.grants.api.model.Problem;
import lab.grants.api.model.Problem.CodeEnum;
import lab.grants.cases.CaseException;
import lab.grants.cases.Wording;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DatabindException;

/** Every error leaves the service from here, as RFC 9457 and with a code of the contract. */
@RestControllerAdvice
class Problems {
    private static final Logger LOG = LoggerFactory.getLogger(Problems.class);

    @ExceptionHandler
    ResponseEntity<Problem> turnedDown(CaseException e) {
        return switch (e) {
            case CaseException.NotFound notFound -> noSuchApplication();
            case CaseException.WrongStatus wrong ->
                answer(
                        HttpStatus.CONFLICT,
                        CodeEnum.WRONG_STATUS,
                        "Зараз це неможливо. Стан заяви: %s.".formatted(Wording.title(wrong.status())));
            case CaseException.ActiveApplicationExists active ->
                answer(
                        HttpStatus.CONFLICT,
                        CodeEnum.ACTIVE_APPLICATION_EXISTS,
                        "Ваше ОСББ уже має чинну заяву %s. Нову можна подати %s."
                                .formatted(
                                        active.number(),
                                        active.againAfterApproval()
                                                ? "після завершення її розгляду"
                                                : "після відмови, закриття або відкликання"));
            case CaseException.BuildingAlreadyFunded funded ->
                answer(
                        HttpStatus.CONFLICT,
                        CodeEnum.BUILDING_ALREADY_FUNDED,
                        "Будинок «%s» уже отримав кошти за заявою %s. Вдруге погодити їх неможливо."
                                .formatted(funded.address(), funded.number()));
            case CaseException.TooManyBuildings many ->
                invalid(List.of(FieldErrors.tooLong(
                        "buildings",
                        "За порядком, який діє для цієї заяви, будинків має бути не більше ніж " + many.most())));
            case CaseException.BuildingNotNamed unnamed -> invalid(List.of(FieldErrors.unnamed("buildings[0]")));
            case CaseException.SubmissionKeyReused reused ->
                answer(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        CodeEnum.IDEMPOTENCY_KEY_REUSED,
                        "Цей ключ уже використано для іншої заяви. Для нової заяви потрібен новий ключ.");
            case CaseException.ReviewerCannotConfirm reviewer ->
                answer(
                        HttpStatus.FORBIDDEN,
                        CodeEnum.REVIEWER_CANNOT_CONFIRM,
                        "Ви розглядали цю заяву, тому рішення має затвердити хтось інший.");
            // The controller knows the places of the defects and tells them itself.
            case CaseException.UnfitDefects unfit -> throw new IllegalStateException(unfit);
        };
    }

    /** The only one of them that version 2 does not know. */
    @ExceptionHandler
    ResponseEntity<Problem> severalBuildings(V1Contract.SeveralBuildings e) {
        return answer(
                HttpStatus.CONFLICT,
                CodeEnum.WRONG_STATUS,
                "У заяві кілька будинків, а ця програма вміє показати лише один. Оновіть її.");
    }

    @ExceptionHandler
    ResponseEntity<Problem> invalid(InvalidRequest e) {
        return invalid(e.errors());
    }

    @ExceptionHandler
    ResponseEntity<Problem> invalid(MethodArgumentNotValidException e) {
        return invalid(FieldErrors.of(e.getAllErrors()));
    }

    /** Comes where the contract also limits a header or a parameter. Only a program can get those wrong. */
    @ExceptionHandler
    ResponseEntity<Problem> invalid(HandlerMethodValidationException e) {
        String parameters = e.getValueResults().stream()
                .map(result -> name(result.getMethodParameter()))
                .collect(Collectors.joining(", "));
        if (!parameters.isEmpty()) {
            return malformed("Неправильне значення: " + parameters);
        }
        return invalid(FieldErrors.of(e.getAllErrors()));
    }

    private static String name(MethodParameter parameter) {
        RequestHeader header = parameter.getParameterAnnotation(RequestHeader.class);
        return header == null ? String.valueOf(parameter.getParameterName()) : header.value();
    }

    @ExceptionHandler
    ResponseEntity<Problem> missing(MissingRequestHeaderException e) {
        return malformed("Бракує заголовка: " + e.getHeaderName());
    }

    @ExceptionHandler
    ResponseEntity<Problem> unreadable(HttpMessageNotReadableException e) {
        String place = e.getCause() instanceof DatabindException mapping ? path(mapping) : "";
        return malformed(
                place.isEmpty() ? "Тіло запиту неможливо прочитати." : "Неправильне або невідоме поле: " + place);
    }

    /** An address with something else than an identifier leads to no application either. */
    @ExceptionHandler
    ResponseEntity<Problem> wrongType(MethodArgumentTypeMismatchException e) {
        return e.getName().equals("applicationId")
                ? noSuchApplication()
                : malformed("Неправильне значення: " + e.getName());
    }

    @ExceptionHandler
    ResponseEntity<Problem> malformed(PageMark.MalformedRequest e) {
        return malformed("Неправильне значення: " + e.getMessage());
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

    private static ResponseEntity<Problem> malformed(String detail) {
        return answer(HttpStatus.BAD_REQUEST, CodeEnum.MALFORMED_REQUEST, detail);
    }

    private static ResponseEntity<Problem> invalid(List<FieldError> errors) {
        Problem problem = problem(
                HttpStatus.UNPROCESSABLE_CONTENT,
                CodeEnum.VALIDATION_FAILED,
                "Полів з помилками: %d.".formatted(errors.size()));
        return builder(HttpStatus.UNPROCESSABLE_CONTENT).body(problem.errors(errors));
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

    /** The path as the contract writes it: equipment[0].price. */
    private static String path(DatabindException e) {
        StringBuilder path = new StringBuilder();
        for (JacksonException.Reference step : e.getPath()) {
            if (step.getPropertyName() == null) {
                path.append('[').append(step.getIndex()).append(']');
            } else {
                path.append(path.isEmpty() ? "" : ".").append(step.getPropertyName());
            }
        }
        return path.toString();
    }
}
