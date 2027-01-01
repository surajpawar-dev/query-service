package com.suraj.groundly.query.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/** How many questions one person asked on one day. */
@Getter
@Setter
@Entity
@Table(name = "daily_usage")
public class DailyUsage {

    @EmbeddedId private Key key;

    @Column(nullable = false)
    private int questions;

    /** The person and the day. */
    @Embeddable
    public record Key(
            @Column(name = "owner_id", nullable = false) String ownerId,
            @Column(name = "usage_day", nullable = false) LocalDate usageDay)
            implements Serializable {}
}
