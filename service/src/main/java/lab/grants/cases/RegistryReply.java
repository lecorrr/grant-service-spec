package lab.grants.cases;

import java.util.List;
import lab.grants.rules.PersonName;

/** What came of asking the state register about an association. */
public sealed interface RegistryReply {
    /** The register has said something. */
    sealed interface Answer extends RegistryReply {}

    /** The heads are those who may act for the association; signatories are left out. */
    record Found(String name, int state, String stateText, String legalFormCode, String legalFormName, List<Head> heads)
            implements Answer {
        public Found {
            heads = List.copyOf(heads);
        }

        public boolean isLedBy(PersonName name) {
            return heads.stream().anyMatch(head -> name.isSameAs(head.lastName(), head.firstMiddleName()));
        }
    }

    /** The register answered, and it does not know the code. */
    record NotFound() implements Answer {}

    /** No answer, a refusal, or an answer nobody can read. It says nothing about the association. */
    record Unavailable() implements RegistryReply {}

    record Head(String lastName, String firstMiddleName) {
        /** Must not get into the log, whoever prints it. */
        @Override
        public String toString() {
            return "Head[...]";
        }
    }
}
