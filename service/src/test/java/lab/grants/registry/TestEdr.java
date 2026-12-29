package lab.grants.registry;

import java.net.URI;
import java.time.Duration;
import lab.grants.registry.EdrProperties.Subsystem;

final class TestEdr {
    static final String TOKEN = "stand-token";

    private TestEdr() {}

    static EdrProperties properties(String url) {
        return new EdrProperties(
                URI.create(url),
                TOKEN,
                Duration.ofMillis(500),
                Duration.ofMillis(50),
                new Subsystem("SEVDEIR-TEST", "GOV", "99000011", "GRANTS"),
                new Subsystem("SEVDEIR-TEST", "GOV", "00015622", "2_MJU_EDR_prod"));
    }
}
