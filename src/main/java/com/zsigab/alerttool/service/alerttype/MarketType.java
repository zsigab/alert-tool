package com.zsigab.alerttool.service.alerttype;

import org.springframework.stereotype.Component;

/** Default market news feeds. */
@Component
public class MarketType implements AlertTypeDefinition {

    public static final String KEY = "MARKET";

    @Override
    public String key() {
        return KEY;
    }

    @Override
    public String displayName() {
        return "Market movements";
    }

    @Override
    public Capabilities capabilities() {
        return new Capabilities(false, false, true, false);
    }
}
