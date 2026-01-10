package com.sylsatra.jmvworldborder.network;

import journeymap.client.api.option.KeyedEnum;

public enum Audience implements KeyedEnum {
    ALL,
    TEAM

    ;

    @Override
    public String getKey() {
        return this.name().toLowerCase();
    }
}
