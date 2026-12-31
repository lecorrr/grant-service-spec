package lab.letters;

import java.time.Instant;
import java.time.InstantSource;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class LetterStore {
    private final JdbcClient db;
    private final InstantSource clock;

    LetterStore(JdbcClient db, InstantSource clock) {
        this.db = db;
        this.clock = clock;
    }

    /** The same letter once more is no new letter. If it has ended already, its program is told again. */
    void receive(String program, Events.LetterRequested request) {
        db.sql("""
                        insert into letters
                            (program, id, requested_at, received_at, next_attempt_at, recipient, subject, text)
                        values (:program, :id, :requestedAt, :now, :now, :to, :subject, :text)
                        on conflict (program, id) do update set reported_at = null
                        where letters.finished_at is not null""")
                .param("program", program)
                .param("id", request.letterId())
                .param("requestedAt", at(request.requestedAt()))
                .param("now", at(clock.instant()))
                .param("to", request.to())
                .param("subject", request.subject())
                .param("text", request.text())
                .update();
    }

    private static OffsetDateTime at(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
