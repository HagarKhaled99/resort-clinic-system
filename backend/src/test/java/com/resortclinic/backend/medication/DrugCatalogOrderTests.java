package com.resortclinic.backend.medication;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.resortclinic.backend.medication.DrugCatalogService.Suggestion;

/** The external catalogue returns hundreds of U.S. products: the plain medicine comes first, packs last. */
class DrugCatalogOrderTests {

    @Test
    void oneMedicineComesBeforeCombinationsAndPacks() {
        List<String> names = Stream.of("{1 (acetaminophen 500 MG Oral Tablet) } Pack", "acetaminophen 250 MG / caffeine 65 MG Oral Tablet",
                        "acetaminophen 500 MG Oral Tablet [Tylenol]", "acetaminophen 500 MG Oral Tablet")
                .map(n -> new Suggestion(n, null, "1", List.of())).sorted(DrugCatalogService.PLAIN_FIRST).map(Suggestion::name).toList();
        assertThat(names).containsExactly("acetaminophen 500 MG Oral Tablet", "acetaminophen 500 MG Oral Tablet [Tylenol]",
                "acetaminophen 250 MG / caffeine 65 MG Oral Tablet", "{1 (acetaminophen 500 MG Oral Tablet) } Pack");
    }
}
