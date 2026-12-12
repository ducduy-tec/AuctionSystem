package com.auction.common.util;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AntiSnipingTest {
    @Test
    void windowIncludesThirtySecondsButExcludesExpiredAndEarlierBids() {
        var end = LocalDateTime.of(2030, 1, 1, 12, 0);
        assertEquals(end, AntiSniping.endTimeAfterBid(end, end.minusSeconds(30).minusNanos(1)));
        assertEquals(end.plusSeconds(30), AntiSniping.endTimeAfterBid(end, end.minusSeconds(30)));
        assertEquals(end, AntiSniping.endTimeAfterBid(end, end));
        assertEquals(end, AntiSniping.endTimeAfterBid(end, end.plusNanos(1)));
    }

    @Test
    void successiveLateBidsExtendFromTheUpdatedDeadline() {
        var end = LocalDateTime.of(2030, 1, 1, 12, 0);
        var first = AntiSniping.endTimeAfterBid(end, end.minusSeconds(1));
        assertEquals(end.plusSeconds(30), first);
        assertEquals(first, AntiSniping.endTimeAfterBid(first, end.minusNanos(1)));
        assertEquals(end.plusSeconds(60), AntiSniping.endTimeAfterBid(first, first.minusSeconds(1)));
    }
}
