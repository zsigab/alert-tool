package com.zsigab.alerttool.service.alerttype;

import static org.assertj.core.api.Assertions.assertThat;

import com.zsigab.alerttool.controller.AlertTypeController;
import java.util.List;
import org.junit.jupiter.api.Test;

class AlertTypeTest {

    private final List<AlertTypeDefinition> types = List.of(
        new NewsType(), new CustomRssType(), new NaturalDisasterType(), new MarketType());

    @Test
    void keysAreUnique() {
        assertThat(types).extracting(AlertTypeDefinition::key).doesNotHaveDuplicates();
    }

    @Test
    void capabilitiesMatchThePlan() {
        assertThat(new NaturalDisasterType().capabilities()).isEqualTo(new Capabilities(true, true, true, false));
        assertThat(new MarketType().capabilities()).isEqualTo(new Capabilities(false, false, true, false));
        assertThat(new NewsType().capabilities()).isEqualTo(new Capabilities(false, false, true, false));
        assertThat(new CustomRssType().capabilities()).isEqualTo(new Capabilities(false, false, true, true));
    }

    @Test
    void controllerListsAllTypesSortedByKey() {
        List<AlertTypeController.AlertTypeView> views = new AlertTypeController(types).list();

        assertThat(views).extracting(AlertTypeController.AlertTypeView::key)
            .containsExactly("CUSTOM_RSS", "MARKET", "NATURAL_DISASTER", "NEWS");
        assertThat(views).allSatisfy(v -> assertThat(v.displayName()).isNotBlank());
    }
}
