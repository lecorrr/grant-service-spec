package lab.registers;

import java.util.List;
import lab.registers.Subject.Head;

/**
 * Who is in the register on the stand. No such code was ever given out: real ones do not start with 99. The people are
 * invented. 99000152 is left out on purpose.
 */
final class StandSubjects {
    private StandSubjects() {}

    static List<Subject> all() {
        return List.of(
                // Written with another apostrophe than people type.
                Subject.association("99000028", "ОСББ «СОКІЛ»", "ДЕМ’ЯНЧУК", "ОЛЕНА ПЕТРІВНА")
                        .withHeads(
                                new Head(Subject.SIGNATORY, "ПРИХОДЬКО-ПРИКЛАД", "АНДРІЙ ВАСИЛЬОВИЧ"),
                                new Head(Subject.HEAD, "ДЕМ’ЯНЧУК", "ОЛЕНА ПЕТРІВНА")),
                Subject.association("99000034", "ОСББ «ЗАТИШОК-7»", "ГНАТЮК", "ЛЕСЯ ОСТАПІВНА"),
                Subject.association("99000040", "ОСББ «ВЕЖА»", "МЕЛЬНИЧЕНКО", "ІГОР СЕМЕНОВИЧ"),
                Subject.association("99000057", "ОСББ «КАШТАН»", "ОСТАПЧУК", "ВІРА ІВАНІВНА")
                        .inState(2, "в стані припинення"),
                Subject.association("99000063", "ОСББ «НАБЕРЕЖНА, 12»", "САВИЦЬКИЙ", "ЮРІЙ БОГДАНОВИЧ"),
                Subject.association("99000075", "ТОВ «КОМФОРТ-СЕРВІС»", "ЛЕВЧУК", "ДЕНИС ОЛЕГОВИЧ")
                        .withForm("240", "ТОВАРИСТВО З ОБМЕЖЕНОЮ ВІДПОВІДАЛЬНІСТЮ"),
                Subject.association("99000092", "ОСББ «ДЖЕРЕЛО»", "ТКАЧУК", "МАРІЯ ІГОРІВНА"),
                Subject.association("99000100", "ОСББ «ЯВІР»", "БОНДАРЕНКО", "ПАВЛО МИКОЛАЙОВИЧ"),
                Subject.association("99000117", "ОСББ «ОБРІЙ»", "КУШНІР", "НАТАЛІЯ АНДРІЇВНА"),
                Subject.association("99000123", "ОСББ «СВІТАНОК»", "ЛИСЕНКО", "ТЕТЯНА ОЛЕКСІЇВНА"),
                Subject.association("99000130", "ОСББ «ТОПОЛЯ»", "ОЛІЙНИК", "СТЕПАН РОМАНОВИЧ"),
                Subject.association("99000146", "ОСББ «КАЛИНА»", "МОРОЗЕНКО", "ОКСАНА ЮРІЇВНА"),
                Subject.association("99000169", "ОСББ «ЛИПА»", "КОВАЛЬСЬКА", "ІРИНА ТАРАСІВНА"),
                Subject.association("99000175", "ОСББ «ВЕРБА»", "РУДЕНКО", "ГАЛИНА СТЕПАНІВНА"),
                Subject.association("99000181", "ОСББ «ЗЛАГОДА»", "ПАНЧЕНКО", "ОЛЬГА ВІКТОРІВНА"));
    }
}
