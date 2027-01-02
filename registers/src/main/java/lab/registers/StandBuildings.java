package lab.registers;

import java.util.List;

/**
 * Which buildings are in the register on the stand. The identifiers begin with 99, which no oblast has, and end like the
 * codes in {@link StandSubjects}. Building 92 is left out on purpose.
 */
final class StandBuildings {
    private StandBuildings() {}

    static List<Building> all() {
        return List.of(
                Building.active("99000002800000012026011530000028", "м. Київ, вул. Прикладна, 12", 9),
                Building.active("99000002800000022026011530000028", "м. Київ, вул. Прикладна, 14", 9),
                Building.active("99000003400000012026011530000034", "м. Рівне, вул. Прикладна, 7", 5),
                Building.active("99000004000000012026011530000040", "м. Харків, просп. Прикладний, 101", 16)
                        .withoutFloors(),
                Building.active("99000005700000012026011530000057", "м. Луцьк, вул. Прикладна, 3", 9),
                Building.active("99000006300000012025060230000063", "м. Черкаси, вул. Набережна, 12", 10)
                        .cancelled(),
                Building.active("99000010000000012026011530000100", "м. Ужгород, вул. Прикладна, 21", 9),
                Building.active("99000011700000012026011530000117", "м. Одеса, вул. Прикладна, 88", 16),
                Building.active("99000012300000012026011530000123", "м. Чернігів, вул. Прикладна, 4", 9),
                Building.active("99000013000000012026011530000130", "м. Вінниця, вул. Прикладна, 18", 5),
                Building.active("99000016900000012026011530000169", "м. Полтава, вул. Прикладна, 6", 10),
                Building.active("99000018100000012026011530000181", "м. Дніпро, вул. Прикладна, 30", 9),
                Building.active("99000018100000022026011530000181", "м. Дніпро, вул. Прикладна, 32", 5),
                Building.active("99000018100000032026011530000181", "м. Дніпро, вул. Прикладна, 34", 9)
                        .cancelled());
    }
}
