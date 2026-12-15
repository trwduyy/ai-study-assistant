package com.aistudy.assistant.chat.service;

import com.aistudy.assistant.chat.entity.Conversation;
import com.aistudy.assistant.chat.entity.ConversationMember;
import com.aistudy.assistant.chat.entity.ConversationType;
import com.aistudy.assistant.chat.repository.ConversationMemberRepository;
import com.aistudy.assistant.chat.repository.ConversationRepository;
import com.aistudy.assistant.identity.entity.User;
import com.aistudy.assistant.identity.entity.UserStatus;
import com.aistudy.assistant.identity.event.UserAdministrativeClassSyncEvent;
import com.aistudy.assistant.identity.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Synchronizes user {@code administrativeClass} assignments and account status with
 * {@link ConversationType#ADMIN_CLASS} group chat memberships.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdministrativeClassChatSyncService {

    private final ConversationRepository conversationRepository;
    private final ConversationMemberRepository conversationMemberRepository;
    private final UserRepository userRepository;

    @EventListener
    @Transactional
    public void onUserAdministrativeClassSync(UserAdministrativeClassSyncEvent event) {
        if (event == null || event.userIds() == null || event.userIds().isEmpty()) {
            return;
        }
        List<User> users = userRepository.findAllById(event.userIds());
        Map<String, Conversation> conversationCache = new HashMap<>();
        for (User user : users) {
            syncSingleUser(user, conversationCache);
        }
    }

    @Transactional
    public void syncUserById(Long userId) {
        if (userId == null) {
            return;
        }
        userRepository.findById(userId).ifPresent(user -> syncSingleUser(user, new HashMap<>()));
    }

    public static String normalizeAdminClass(String raw) {
        return StringUtils.hasText(raw) ? raw.trim() : null;
    }

    public static String toAdminClassKey(String normalizedAdminClass) {
        return normalizedAdminClass != null ? normalizedAdminClass.toLowerCase(Locale.ROOT) : null;
    }

    private void syncSingleUser(User user, Map<String, Conversation> conversationCache) {
        if (user == null || user.getId() == null) {
            return;
        }

        String normalizedAdminClass = normalizeAdminClass(user.getAdministrativeClass());
        String targetKey = user.getStatus() == UserStatus.ACTIVE
                ? toAdminClassKey(normalizedAdminClass)
                : null;

        Instant now = Instant.now();
        List<ConversationMember> activeMemberships =
                conversationMemberRepository.findActiveAdminClassMemberships(user.getId());

        boolean alreadyActiveInTarget = false;
        for (ConversationMember membership : activeMemberships) {
            String memberKey = membership.getConversation().getAdministrativeClassKey();
            if (targetKey != null && Objects.equals(targetKey, memberKey)) {
                alreadyActiveInTarget = true;
            } else {
                membership.setLeftAt(now);
                conversationMemberRepository.save(membership);
                log.debug("Revoked ADMIN_CLASS chat membership userId={} conversationId={}",
                        user.getId(), membership.getConversation().getId());
            }
        }

        if (targetKey == null || alreadyActiveInTarget) {
            return;
        }

        Conversation conversation = conversationCache.computeIfAbsent(targetKey, key ->
                conversationRepository.findByAdministrativeClassKey(key)
                        .orElseGet(() -> conversationRepository.save(Conversation.builder()
                                .type(ConversationType.ADMIN_CLASS)
                                .administrativeClass(normalizedAdminClass)
                                .administrativeClassKey(key)
                                .build()))
        );

        upsertActiveMember(conversation, user, now);
        log.debug("Activated userId={} in ADMIN_CLASS conversationId={} (administrativeClass={})",
                user.getId(), conversation.getId(), normalizedAdminClass);
    }

    private void upsertActiveMember(Conversation conversation, User user, Instant now) {
        ConversationMember existing = conversationMemberRepository
                .findByConversationIdAndUserId(conversation.getId(), user.getId())
                .orElse(null);
        if (existing != null) {
            if (existing.getLeftAt() != null) {
                existing.setLeftAt(null);
                existing.setJoinedAt(now);
                conversationMemberRepository.save(existing);
            }
        } else {
            conversationMemberRepository.save(ConversationMember.builder()
                    .conversation(conversation)
                    .user(user)
                    .joinedAt(now)
                    .leftAt(null)
                    .build());
        }
    }
}
