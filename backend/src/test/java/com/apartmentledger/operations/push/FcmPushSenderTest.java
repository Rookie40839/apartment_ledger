package com.apartmentledger.operations.push;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.junit.jupiter.api.Test;

class FcmPushSenderTest {

    @Test
    void theLinkTravelsAsMessageData_andIsLeftOutWhenThereIsNone() {
        assertEquals(Map.of("link", "/resident/dues/bill/b1"), FcmPushSender.data("/resident/dues/bill/b1"));
        assertEquals(Map.of(), FcmPushSender.data(null));
        assertEquals(Map.of(), FcmPushSender.data(" "));
    }
}
