package com.foodrescue.common.communication;

public enum RequestType {
    PING,
    GET_MENU,
    GET_MENU_ITEM,
    GET_DONATION_MENU,
    CREATE_DONATION,
    GET_DONATION,
    GET_DONATIONS,
    GET_INCIDENT,
    GET_SETTINGS,
    GET_USERS,

    // DEV-04: Authentication, Registration & Approval
    REGISTER,
    LOGIN,
    LOGOUT,
    GET_REGISTRATION_REQUESTS,
    APPROVE_REGISTRATION,
    REJECT_REGISTRATION,

    // DEV-05: Restaurant menu (the restaurant is taken from the session)
    GET_MY_MENU,
    ADD_MENU_ITEM,
    UPDATE_MENU_ITEM,
    REMOVE_MENU_ITEM
}