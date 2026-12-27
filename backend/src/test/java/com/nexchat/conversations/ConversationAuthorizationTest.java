package com.nexchat.conversations;

import com.nexchat.common.exception.ApiException;
import com.nexchat.messages.MessageRepository;
import com.nexchat.users.UserBlockRepository;
import com.nexchat.users.UserRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class ConversationAuthorizationTest {

    @Test
    void nonMemberCannotAccessPrivateConversation() {
        ConversationRepository convRepo = mock(ConversationRepository.class);
        ConversationMemberRepository memberRepo = mock(ConversationMemberRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        UserBlockRepository blockRepo = mock(UserBlockRepository.class);
        MessageRepository msgRepo = mock(MessageRepository.class);

        UUID convId = UUID.randomUUID();
        UUID intruderId = UUID.randomUUID();
        when(memberRepo.findByIdConversationIdAndIdUserId(convId, intruderId)).thenReturn(Optional.empty());

        ConversationController controller = new ConversationController(convRepo, memberRepo, userRepo, blockRepo, msgRepo);
        ApiException ex = assertThrows(ApiException.class, () -> controller.assertMember(convId, intruderId));
        assertEquals("FORBIDDEN_CONVERSATION", ex.getCode());
    }
}
