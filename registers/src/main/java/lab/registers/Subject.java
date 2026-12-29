package lab.registers;

import java.util.List;

/** One legal entity in the register. */
public record Subject(
        String code, String name, int state, String stateText, String formCode, String formName, List<Head> heads) {

    /** The register's codes for the people of a legal entity. */
    public static final int SIGNATORY = 2;

    public static final int HEAD = 3;

    public static final String ASSOCIATION_FORM = "855";

    public Subject {
        heads = List.copyOf(heads);
    }

    /** An association that nothing is wrong with. */
    public static Subject association(String code, String name, String headLastName, String headFirstMiddleName) {
        return new Subject(
                code,
                name,
                1,
                "зареєстровано",
                ASSOCIATION_FORM,
                "ОБ'ЄДНАННЯ СПІВВЛАСНИКІВ БАГАТОКВАРТИРНОГО БУДИНКУ",
                List.of(new Head(HEAD, headLastName, headFirstMiddleName)));
    }

    public Subject inState(int otherState, String otherStateText) {
        return new Subject(code, name, otherState, otherStateText, formCode, formName, heads);
    }

    public Subject withForm(String otherFormCode, String otherFormName) {
        return new Subject(code, name, state, stateText, otherFormCode, otherFormName, heads);
    }

    public Subject withHeads(Head... others) {
        return new Subject(code, name, state, stateText, formCode, formName, List.of(others));
    }

    /** The register's own key. SearchSubjects tells it, SubjectDetail asks for it. */
    String id() {
        return "5" + code.substring(2);
    }

    public record Head(int role, String lastName, String firstMiddleName) {
        String roleText() {
            return role == HEAD ? "керівник" : "підписант";
        }
    }
}
