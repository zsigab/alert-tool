package com.zsigab.alerttool.service.subscription;

import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.Subscription;
import com.zsigab.alerttool.repository.AlertRepository;
import com.zsigab.alerttool.repository.SubscriptionRepository;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Finds the subscriptions that match an alert. SQL gives a coarse list of candidates.
 * {@link MatchRules} makes the final decision. M4 uses the result to write delivery rows.
 */
@Service
public class SubscriptionMatcher {

    private final SubscriptionRepository subscriptions;
    private final AlertRepository alerts;

    public SubscriptionMatcher(SubscriptionRepository subscriptions, AlertRepository alerts) {
        this.subscriptions = subscriptions;
        this.alerts = alerts;
    }

    /** Gives the matching subscriptions for a saved alert. The list is empty if the alert is not known. */
    public List<Subscription> findMatches(long alertId) {
        return alerts.findById(alertId).map(this::findMatches).orElse(List.of());
    }

    public List<Subscription> findMatches(Alert alert) {
        return subscriptions.findCandidates(alert).stream()
            .filter(s -> MatchRules.matches(s, alert))
            .toList();
    }
}
