package lab.grants.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Base64;
import java.util.UUID;
import lab.grants.cases.WorkItem.Place;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PageMarkTest {
    @Test
    void markLeadsBackToItsPlace() {
        Place place = new Place(LocalDate.of(2027, 1, 28), UUID.fromString("01a2c200-a1d4-78ad-84b9-266f1ada3a11"));

        String mark = PageMark.write(place);

        assertThat(mark).matches("[A-Za-z0-9_-]+");
        assertThat(PageMark.read(mark)).isEqualTo(place);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "2027-01-28",
                "2027-02-3001a2c200-a1d4-78ad-84b9-266f1ada3a11",
                "2027-01-28 01a2c200-a1d4-78ad-84b9-266f1ada3a11",
                "2027-01-28not-an-identifier"
            })
    void anythingElseIsNotAMark(String text) {
        String mark = Base64.getUrlEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> PageMark.read(mark)).isInstanceOf(PageMark.MalformedRequest.class);
        assertThatThrownBy(() -> PageMark.read("*" + text)).isInstanceOf(PageMark.MalformedRequest.class);
    }
}
