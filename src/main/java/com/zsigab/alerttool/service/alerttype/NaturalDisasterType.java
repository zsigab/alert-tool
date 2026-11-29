package com.zsigab.alerttool.service.alerttype;

import org.springframework.stereotype.Component;

/** GDACS, USGS, and NWS together. The user does not select the source. */
@Component
public class NaturalDisasterType implements AlertTypeDefinition {

    public static final String KEY = "NATURAL_DISASTER";

    @Override
    public String key() {
        return KEY;
    }

    @Override
    public String displayName() {
        return "Natural disasters";
    }

    @Override
    public Capabilities capabilities() {
        return new Capabilities(true, true, true, false);
    }
}
