package com.bundle.orbit.battle;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BattleEventsTest {
    @Test
    void chatReachesBothPlayersOnTheirExistingSockets() throws Exception {
        BattleEvents events = new BattleEvents();
        WebSocketSession first = mock(WebSocketSession.class);
        WebSocketSession second = mock(WebSocketSession.class);
        when(first.isOpen()).thenReturn(true);
        when(second.isOpen()).thenReturn(true);
        events.subscribe("alice", first);
        events.subscribe("bob", second);

        events.chat(List.of("alice", "bob"), "match-1", 0, "hello", 123L);

        verify(first).sendMessage(argThat(message -> message instanceof TextMessage text
                && text.getPayload().contains("\"type\":\"chat.sent\"")));
        verify(second).sendMessage(argThat(message -> message instanceof TextMessage text
                && text.getPayload().contains("\"messageId\":\"hello\"")));
    }
}
