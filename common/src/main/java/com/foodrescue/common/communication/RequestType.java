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

    // DEV-04: Authentication, Registration & Approval
    REGISTER,
    LOGIN,
    LOGOUT,
    GET_REGISTRATION_REQUESTS,
    APPROVE_REGISTRATION,
    REJECT_REGISTRATION
}