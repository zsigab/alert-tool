package com.zsigab.alerttool.service.alerttype;

import org.springframework.stereotype.Component;

/** A feed URL from the user. */
@Component
public class CustomRssType implements AlertTypeDefinition {

    public static final String KEY = "CUSTOM_RSS";

    @Override
    public String key() {
        return KEY;
    }

    @Override
    public String displayName() {
        return "Custom RSS";
    }

    @Override
    public Capabilities capabilities() {
        return new Capabilities(false, false, true, true);
    }
}
