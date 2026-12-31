package lab.letters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

class EraserIT extends FullService {
    @Autowired
    Eraser eraser;

    @Test
    @DisplayName("AC-N09.1 Thirty days after its end a letter is only a number, its times and an outcome")
    void addressAndTextAreErased() {
        ObjectNode request = request();
        MAIL.answer("RCPT", "550 5.1.1 No such mailbox");
        ask(request);
        awaitNews(request);
        MAIL.behaveAgain();
        await().until(() -> row(request).get("reported_at") != null);
        Map<String, Object> complete = row(request);

        clock.forward(Duration.ofDays(30).minusHours(1));
        eraser.erase();
        assertThat(row(request)).isEqualTo(complete);
        clock.forward(Duration.ofHours(1));
        eraser.erase();

        Map<String, Object> erased = row(request);
        assertThat(erased.remove("erased_at")).isNotNull();
        for (String personal : List.of("recipient", "subject", "text", "reason")) {
            assertThat(complete.remove(personal)).isNotNull();
            assertThat(erased.remove(personal)).isNull();
        }
        complete.remove("erased_at");
        assertThat(erased).isEqualTo(complete);
    }

    @Test
    void programMayAskAboutAnErasedLetter() {
        ObjectNode request = request();
        ask(request);
        awaitNews(request);
        clock.forward(Duration.ofDays(30));
        eraser.erase();

        ask(request);

        await().until(() -> news(request).size() == 2);
        assertThat(news(request).getLast().event())
                .isEqualTo(news(request).getFirst().event());
        assertThat(mails(request)).hasSize(1);
        assertThat(row(request)).containsEntry("text", null);
    }

    private Map<String, Object> row(JsonNode request) {
        return db.sql("select * from letters where id = :id")
                .param("id", id(request))
                .query()
                .singleRow();
    }
}
