package com.zsigab.alerttool.controller;

import com.zsigab.alerttool.service.alerttype.AlertTypeDefinition;
import com.zsigab.alerttool.service.alerttype.Capabilities;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Gives the alert types and their capabilities to the UI. */
@RestController
public class AlertTypeController {

    /** One alert type in the API. */
    public record AlertTypeView(String key, String displayName, Capabilities capabilities) {
    }

    private final List<AlertTypeDefinition> types;

    public AlertTypeController(List<AlertTypeDefinition> types) {
        this.types = types;
    }

    @GetMapping("/api/alert-types")
    public List<AlertTypeView> list() {
        return types.stream()
            .sorted(java.util.Comparator.comparing(AlertTypeDefinition::key))
            .map(t -> new AlertTypeView(t.key(), t.displayName(), t.capabilities()))
            .toList();
    }
}
