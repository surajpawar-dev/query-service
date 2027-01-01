package com.suraj.groundly.query.dto;

/** Who can open a shared chat link. */
public enum ShareAudience {
    /** Anyone with the link, signed in or not. */
    ANYONE,
    /** Only people signed in to the platform. */
    SIGNED_IN
}
