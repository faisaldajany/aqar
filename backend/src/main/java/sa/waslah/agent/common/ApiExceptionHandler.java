package sa.waslah.agent.common;

import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.RecordComponent;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.TypeMismatchException;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.RestClientException;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import sa.waslah.agent.llm.Llm;

@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Map<String, String>> api(ApiException e) {
        return ResponseEntity.status(e.status()).body(Map.of("error", e.code(), "message", e.getMessage()));
    }

    /**
     * Names the field that is wrong and what is wrong with it. "message" is for the first invalid field in the form's
     * order; "fields" has a message for each invalid field, so a form can mark every one.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, Object>> invalid(MethodArgumentNotValidException e) {
        Object target = e.getBindingResult().getTarget();
        List<FieldError> errors = new ArrayList<>(e.getBindingResult().getFieldErrors());
        errors.sort(Comparator.<FieldError>comparingInt(fe -> order(target, fe.getField()))
                .thenComparingInt(fe -> ValidationMessages.required(fe) ? 0 : 1));
        Map<String, String> fields = new LinkedHashMap<>();
        for (FieldError fe : errors) fields.putIfAbsent(fe.getField(), ValidationMessages.of(fe));
        String first = fields.isEmpty() ? "" : fields.keySet().iterator().next();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", "invalid_input");
        body.put("field", first);
        body.put("fields", fields);
        body.put("message", fields.isEmpty() ? ValidationMessages.GENERIC : fields.get(first));
        return ResponseEntity.badRequest().body(body);
    }

    /** Position of the field in the request record, so the first message is for the first wrong field on the form. */
    static int order(Object target, String field) {
        if (target == null || !target.getClass().isRecord() || field == null) return 0;
        String base = field.split("[.\\[]", 2)[0];
        RecordComponent[] components = target.getClass().getRecordComponents();
        for (int i = 0; i < components.length; i++) {
            if (components[i].getName().equals(base)) return i;
        }
        return components.length;
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String, String>> conflict(DataIntegrityViolationException e) {
        String state = e.getMostSpecificCause() instanceof SQLException sql ? sql.getSQLState() : null;
        if ("23505".equals(state)) return answer(HttpStatus.CONFLICT, "conflict", "البيانات موجودة من قبل");
        if ("23503".equals(state)) return answer(HttpStatus.CONFLICT, "conflict", "مرتبط بشي ثاني، فما يتغير الآن");
        // A value our own checks should have stopped: a bug, so it is logged as one.
        log.error("The database refused a value: {}", e.getMostSpecificCause().getMessage());
        return answer(HttpStatus.BAD_REQUEST, "bad_value", "بعض البيانات ناقصة أو غير صحيحة. راجعها وأعد المحاولة");
    }

    /** The database is restarting, full or too slow: it passes, and nothing was saved. */
    @ExceptionHandler({TransientDataAccessException.class, DataAccessResourceFailureException.class, RecoverableDataAccessException.class, CannotCreateTransactionException.class})
    ResponseEntity<Map<String, String>> busy(Exception e) {
        log.error("Database not available: {}", e.getMessage());
        return answer(HttpStatus.SERVICE_UNAVAILABLE, "busy", "الخادم مشغول الآن، وما انحفظ شي. أعد المحاولة بعد شوي");
    }

    /** Someone else's service, where the caller had no better words for it. Its client has reported it already. */
    @ExceptionHandler({Llm.LlmException.class, RestClientException.class})
    ResponseEntity<Map<String, String>> outside(Exception e) {
        log.warn("An outside service failed: {}", e.getMessage());
        return answer(HttpStatus.BAD_GATEWAY, "outside_unavailable", "خدمة نعتمد عليها ما ردت الآن. أعد المحاولة بعد شوي");
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Map<String, String>> tooLarge(MaxUploadSizeExceededException e) {
        return answer(HttpStatus.PAYLOAD_TOO_LARGE, "too_large", "الملف كبير. الحد 5 ميجابايت");
    }

    /** The page asked for something in a way this version does not read, usually a page left open over an update. */
    @ExceptionHandler({HttpMessageNotReadableException.class, TypeMismatchException.class, MissingServletRequestParameterException.class,
            MissingServletRequestPartException.class, HttpMediaTypeNotSupportedException.class})
    ResponseEntity<Map<String, String>> unreadable(Exception e) {
        log.warn("Request not read: {}", e.getMessage());
        return answer(HttpStatus.BAD_REQUEST, "bad_request", "ما فهمنا الطلب. حدث الصفحة وأعد المحاولة");
    }

    /** They closed the page before the answer. Nobody is there to read one. */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    void left(AsyncRequestNotUsableException e) {
        log.debug("The visitor left: {}", e.getMessage());
    }

    private static ResponseEntity<Map<String, String>> answer(HttpStatus status, String code, String words) {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("error", code);
        body.put("message", words);
        String id = MDC.get("requestId");
        if (id != null) body.put("requestId", id);
        return ResponseEntity.status(status).body(body);
    }

    /**
     * Anything unexpected. Logged here, while the request id is still on the log line, and answered with a message
     * the portal can show plus that id, so a reported error can be found in the logs. Errors Spring maps itself
     * (404, 405, unreadable JSON, a security refusal...) are passed on and keep their status.
     */
    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, String>> unexpected(Exception e, HttpServletRequest req) throws Exception {
        if (springMaps(e)) throw e;
        log.error("Unexpected error on {} {}", req.getMethod(), req.getRequestURI(), e);
        String lang = req.getHeader("Accept-Language");
        Map<String, String> body = new LinkedHashMap<>();
        body.put("error", "internal");
        body.put("message", lang != null && lang.startsWith("en")
                ? "Something went wrong on our side and your request didn't complete. Try again; if it happens again, report it."
                : "حدث خطأ من جهتنا ولم يكتمل طلبك. أعد المحاولة، وإن تكرر فأبلغنا.");
        String id = MDC.get("requestId");
        if (id != null) body.put("requestId", id);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }

    /** Errors Spring already answers with the right status. */
    static boolean springMaps(Exception e) {
        return e instanceof ErrorResponse || e instanceof TypeMismatchException || e instanceof HttpMessageNotReadableException
                || e instanceof BindException || e instanceof AccessDeniedException || e instanceof AuthenticationException
                || AnnotatedElementUtils.hasAnnotation(e.getClass(), ResponseStatus.class);
    }
}
