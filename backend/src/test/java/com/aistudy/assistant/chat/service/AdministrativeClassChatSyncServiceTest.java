package com.aistudy.assistant.chat.service;

import com.aistudy.assistant.chat.entity.Conversation;
import com.aistudy.assistant.chat.entity.ConversationMember;
import com.aistudy.assistant.chat.entity.ConversationType;
import com.aistudy.assistant.chat.repository.ConversationMemberRepository;
import com.aistudy.assistant.chat.repository.ConversationRepository;
import com.aistudy.assistant.identity.entity.User;
import com.aistudy.assistant.identity.entity.UserRole;
import com.aistudy.assistant.identity.entity.UserStatus;
import com.aistudy.assistant.identity.event.UserAdministrativeClassSyncEvent;
import com.aistudy.assistant.identity.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdministrativeClassChatSyncServiceTest {

    @Mock
    private ConversationRepository conversationRepository;
    @Mock
    private ConversationMemberRepository conversationMemberRepository;
    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private AdministrativeClassChatSyncService syncService;

    @Test
    @DisplayName("sync creates ADMIN_CLASS conversation with normalized key and activates member")
    void onUserSync_CreatesRoomAndActivatesMember() {
        User student = User.builder()
                .id(7L)
                .fullName("Nguyễn Trung Duy")
                .administrativeClass("  AT19A  ")
                .role(UserRole.STUDENT)
                .status(UserStatus.ACTIVE)
                .build();

        when(userRepository.findAllById(List.of(7L))).thenReturn(List.of(student));
        when(conversationMemberRepository.findActiveAdminClassMemberships(7L)).thenReturn(List.of());
        when(conversationRepository.findByAdministrativeClassKey("at19a")).thenReturn(Optional.empty());
        when(conversationRepository.save(any(Conversation.class))).thenAnswer(inv -> {
            Conversation c = inv.getArgument(0);
            c.setId(88L);
            return c;
        });
        when(conversationMemberRepository.findByConversationIdAndUserId(88L, 7L)).thenReturn(Optional.empty());

        syncService.onUserAdministrativeClassSync(UserAdministrativeClassSyncEvent.ofUser(7L));

        ArgumentCaptor<Conversation> convCaptor = ArgumentCaptor.forClass(Conversation.class);
        verify(conversationRepository).save(convCaptor.capture());
        assertEquals(ConversationType.ADMIN_CLASS, convCaptor.getValue().getType());
        assertEquals("AT19A", convCaptor.getValue().getAdministrativeClass());
        assertEquals("at19a", convCaptor.getValue().getAdministrativeClassKey());

        ArgumentCaptor<ConversationMember> memberCaptor = ArgumentCaptor.forClass(ConversationMember.class);
        verify(conversationMemberRepository).save(memberCaptor.capture());
        assertEquals(7L, memberCaptor.getValue().getUser().getId());
        assertNull(memberCaptor.getValue().getLeftAt());
    }

    @Test
    @DisplayName("sync revokes old ADMIN_CLASS membership when user changes administrativeClass or becomes LOCKED")
    void sync_MovesAndRevokesMemberships() {
        Conversation oldRoom = Conversation.builder()
                .id(10L)
                .type(ConversationType.ADMIN_CLASS)
                .administrativeClass("AT19A")
                .administrativeClassKey("at19a")
                .build();
        Conversation newRoom = Conversation.builder()
                .id(11L)
                .type(ConversationType.ADMIN_CLASS)
                .administrativeClass("AT19B")
                .administrativeClassKey("at19b")
                .build();

        User student = User.builder()
                .id(7L)
                .fullName("Nguyễn Trung Duy")
                .administrativeClass("AT19B")
                .role(UserRole.STUDENT)
                .status(UserStatus.ACTIVE)
                .build();

        ConversationMember oldMembership = ConversationMember.builder()
                .id(100L)
                .conversation(oldRoom)
                .user(student)
                .joinedAt(Instant.now().minusSeconds(3600))
                .leftAt(null)
                .build();

        when(userRepository.findById(7L)).thenReturn(Optional.of(student));
        when(conversationMemberRepository.findActiveAdminClassMemberships(7L)).thenReturn(List.of(oldMembership));
        when(conversationRepository.findByAdministrativeClassKey("at19b")).thenReturn(Optional.of(newRoom));
        when(conversationMemberRepository.findByConversationIdAndUserId(11L, 7L)).thenReturn(Optional.empty());

        syncService.syncUserById(7L);

        assertNotNull(oldMembership.getLeftAt());
        verify(conversationMemberRepository).save(oldMembership);

        ArgumentCaptor<ConversationMember> addedCaptor = ArgumentCaptor.forClass(ConversationMember.class);
        verify(conversationMemberRepository, org.mockito.Mockito.times(2)).save(addedCaptor.capture());
        ConversationMember newMembership = addedCaptor.getAllValues().get(1);
        assertEquals(11L, newMembership.getConversation().getId());
        assertNull(newMembership.getLeftAt());
    }
}
