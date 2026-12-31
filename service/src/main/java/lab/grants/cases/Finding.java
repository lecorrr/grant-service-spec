package lab.grants.cases;

/**
 * What does not match between an application and the registers. The rules are in registry-findings.dmn and
 * building-findings.dmn.
 */
public enum Finding {
    NOT_FOUND,
    NOT_ACTIVE,
    OTHER_LEGAL_FORM,
    OTHER_HEAD,
    FLOORS_NOT_CONFIRMED,
    OTHER_FLOORS,
    BUILDING_NOT_FOUND,
    BUILDING_CANCELLED
}
