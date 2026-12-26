package com.resortclinic.backend.dss;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Which medicine groups a written allergy means, as prefixes of WHO ATC codes ("penicillin" -> J01C). Used for the
 * always-on allergy warning, for medicines of the stock, of the catalogue and typed by hand. The grouping follows the ATC
 * classification; how strongly two members of a group cross-react is for the doctor to judge (docs/DSS-PROPOSAL.md).
 */
final class AllergyClasses {

    record Group(String label, List<String> terms, List<String> atc) {
        boolean contains(Collection<String> codes) {
            return codes.stream().anyMatch(c -> atc.stream().anyMatch(c::startsWith));
        }
    }

    static final List<Group> GROUPS = List.of(
            new Group("penicillins", List.of("penicillin"), List.of("J01C")),
            new Group("beta-lactam antibiotics", List.of("beta-lactam", "beta lactam", "betalactam"), List.of("J01C", "J01D")),
            new Group("cephalosporins", List.of("cephalosporin", "cefalosporin"), List.of("J01DB", "J01DC", "J01DD", "J01DE")),
            new Group("sulfonamide antibiotics", List.of("sulfa", "sulpha", "sulfonamide", "sulphonamide"),
                    List.of("J01EB", "J01EC", "J01ED", "J01EE", "D06BA")),
            new Group("macrolides", List.of("macrolide"), List.of("J01FA")),
            new Group("quinolones", List.of("quinolone", "fluoroquinolone"), List.of("J01MA", "S01AE")),
            new Group("tetracyclines", List.of("tetracycline"), List.of("J01AA")),
            new Group("NSAIDs / salicylates", List.of("nsaid", "painkiller", "anti-inflammator", "antiinflammator"),
                    List.of("M01A", "M02AA", "N02BA")),
            new Group("opioids", List.of("opioid", "opiate"), List.of("N02A", "R05DA")));

    private AllergyClasses() {
    }

    /** The group the entry names, or the group of a medicine the entry names; and the medicine must belong to it. */
    static Group match(String entry, Collection<String> medicineCodes, Map<String, List<String>> knownNames) {
        for (Group g : GROUPS) {
            if (!g.contains(medicineCodes)) continue;
            if (g.terms().stream().anyMatch(t -> MedicationSafetyService.containsWord(entry, t))) return g;
            for (Map.Entry<String, List<String>> known : knownNames.entrySet()) {
                if (MedicationSafetyService.containsWord(entry, known.getKey()) && g.contains(known.getValue())) return g;
            }
        }
        return null;
    }
}
