package lab.grants.web;

import java.util.List;
import lab.grants.api.model.FieldError;

/** The request can be read, but some of its fields are wrong. */
final class InvalidRequest extends RuntimeException {
    private static final long serialVersionUID = 1;
    private final transient List<FieldError> errors;

    InvalidRequest(List<FieldError> errors) {
        super(errors.size() + " fields");
        this.errors = List.copyOf(errors);
    }

    List<FieldError> errors() {
        return errors;
    }
}
