package com.suraj.groundly.query.claims;

import java.util.List;

/** Every sentence of the checked text with its verdict, in order, and how many got each verdict. */
public record ClaimCheckResponse(
        List<ClaimResult> claims, int supported, int contradicted, int notFound, int notChecked) {

    public static ClaimCheckResponse of(List<ClaimResult> claims) {
        return new ClaimCheckResponse(
                List.copyOf(claims),
                count(claims, ClaimVerdict.SUPPORTED),
                count(claims, ClaimVerdict.CONTRADICTED),
                count(claims, ClaimVerdict.NOT_FOUND),
                count(claims, ClaimVerdict.NOT_CHECKED));
    }

    private static int count(List<ClaimResult> claims, ClaimVerdict verdict) {
        return (int) claims.stream().filter(claim -> claim.verdict() == verdict).count();
    }
}
