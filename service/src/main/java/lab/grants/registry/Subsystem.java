package lab.grants.registry;

import jakarta.validation.constraints.NotBlank;

/** An address in Trembita: whose system it is, and which one. */
record Subsystem(
        @NotBlank String instance,
        @NotBlank String memberClass,
        @NotBlank String memberCode,
        @NotBlank String subsystemCode) {}
