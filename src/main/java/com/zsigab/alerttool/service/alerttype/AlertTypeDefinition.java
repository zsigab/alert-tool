package com.zsigab.alerttool.service.alerttype;

/**
 * An alert type is what the user subscribes to. Each type is one Spring bean.
 * To add a type, add a bean and its sources.
 */
public interface AlertTypeDefinition {

    /** Stable key. The database stores it in the columns {@code alert_type}. */
    String key();

    String displayName();

    Capabilities capabilities();
}
