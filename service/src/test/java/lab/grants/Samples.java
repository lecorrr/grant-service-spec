package lab.grants;

import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicInteger;
import lab.registers.Subject;
import tools.jackson.databind.node.ObjectNode;

/** Requests as the contract wants them, to be sent as they are or to be spoiled by a test. */
final class Samples {
    static final String HEAD_LAST_NAME = "ГНАТЮК";
    static final String HEAD_FIRST_MIDDLE_NAME = "ЛЕСЯ ОСТАПІВНА";

    private static final AtomicInteger CODES = new AtomicInteger(10_000_000);

    private Samples() {}

    /** An association that no other test knows. */
    static Subject association() {
        String code = Integer.toString(CODES.incrementAndGet());
        return Subject.association(code, "ОСББ «ДІМ " + code + "»", HEAD_LAST_NAME, HEAD_FIRST_MIDDLE_NAME);
    }

    static ObjectNode application(LocalDate meeting) {
        return (ObjectNode) Client.JSON.readTree("""
                {"head": {"lastName": "Гнатюк", "firstName": "Леся", "middleName": "Остапівна"},
                 "contact": {"email": "head@osbb.example.com", "phone": "+380671234567"},
                 "building": {"address": "м. Київ, вул. Прикладна, 12", "floors": 9, "apartments": 144, "lifts": 4},
                 "equipment": [
                    {"kind": "INVERTER", "name": "Гібридний інвертор 12 кВт", "quantity": 1, "price": "185000.00"},
                    {"kind": "BATTERY", "name": "Акумулятор LiFePO4 5 кВт·год", "quantity": 3, "price": "100000.15"}],
                 "meeting": {"number": "3/2026", "heldOn": "%s"}}""".formatted(meeting));
    }
}
