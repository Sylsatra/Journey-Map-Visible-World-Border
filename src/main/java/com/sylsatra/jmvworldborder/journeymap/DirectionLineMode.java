package com.sylsatra.jmvworldborder.journeymap;

import journeymap.client.api.option.KeyedEnum;

public enum DirectionLineMode implements KeyedEnum {
    EDGE("To border edge"),
    CENTER("To border center");

    private final String key;

    DirectionLineMode(String key) {
        this.key = key;
    }

    @Override
    public String getKey() {
        return key;
    }
}
