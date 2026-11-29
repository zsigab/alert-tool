package com.zsigab.alerttool.service.alerttype;

import org.springframework.stereotype.Component;

/** Default news feeds. */
@Component
public class NewsType implements AlertTypeDefinition {

    public static final String KEY = "NEWS";

    @Override
    public String key() {
        return KEY;
    }

    @Override
    public String displayName() {
        return "News";
    }

    @Override
    public Capabilities capabilities() {
        return new Capabilities(false, false, true, false);
    }
}
