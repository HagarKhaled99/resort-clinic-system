package com.resortclinic.backend.medication;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;

/** Which of several openFDA labels is used: the ingredient alone before a combination, oral first when the route is unknown. */
class DrugLabelChoiceTests {

    private static String label(String substances, String route, String id) {
        return "{\"set_id\":\"" + id + "\",\"effective_time\":\"20261216\",\"contraindications\":[\"text of " + id + "\"],"
                + "\"openfda\":{\"generic_name\":[\"X\"],\"substance_name\":[" + substances + "],\"route\":[\"" + route + "\"]}}";
    }

    @Test
    void theSingleIngredientLabelWins() {
        var results = JsonMapper.builder().build().readTree("[" + label("\"A\",\"B\"", "ORAL", "combination") + ","
                + label("\"A\"", "TOPICAL", "cream") + "," + label("\"A\"", "ORAL", "tablet") + "]");
        var any = DrugLabelService.choose(results, "ANY");
        assertThat(any.setId()).isEqualTo("tablet");
        assertThat(any.date()).isEqualTo("2026-12-16");
        assertThat(any.contraindications()).isEqualTo("text of tablet");
        assertThat(any.interactions()).isEmpty();
        assertThat(DrugLabelService.choose(results, "TOPICAL").setId()).isEqualTo("cream");
        assertThat(DrugLabelService.choose(JsonMapper.builder().build().readTree("[]"), "ANY").status()).isEqualTo(DrugLabelService.Status.NOT_FOUND);
    }
}
