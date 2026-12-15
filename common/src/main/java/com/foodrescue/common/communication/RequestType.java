package com.foodrescue.common.communication;

public enum RequestType {
    PING,
    GET_MENU,
    GET_MENU_ITEM,
    GET_DONATION,
    GET_DONATIONS,
    GET_INCIDENT,
    GET_SETTINGS,
    GET_USERS,
    // DEV-08: handled by FoodRescueServer itself, because they need the client's connection
    SUBSCRIBE_NOTIFICATIONS,
    UNSUBSCRIBE_NOTIFICATIONS
}
