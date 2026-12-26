package com.resortclinic.backend.medication;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** GET /api/drug-catalog?q=augm – doctor: medicines that are not in the clinic's stock (RxNav; only the name is sent). */
@RestController
public class DrugCatalogController {

    private final DrugCatalogService catalog;

    public DrugCatalogController(DrugCatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/api/drug-catalog")
    @PreAuthorize("hasRole('DOCTOR')")
    public DrugCatalogService.SearchResult search(@RequestParam String q) {
        return catalog.search(q.length() > 100 ? q.substring(0, 100) : q);
    }
}
