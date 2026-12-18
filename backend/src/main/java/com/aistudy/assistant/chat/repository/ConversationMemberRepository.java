package com.aistudy.assistant.chat.repository;

import com.aistudy.assistant.chat.dto.ConversationMemberResponse;
import com.aistudy.assistant.chat.entity.ConversationMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ConversationMemberRepository extends JpaRepository<ConversationMember, Long> {

    Optional<ConversationMember> findByConversationIdAndUserId(Long conversationId, Long userId);

    boolean existsByConversationIdAndUserIdAndLeftAtIsNull(Long conversationId, Long userId);

    @Query("""
            SELECT cm
            FROM ConversationMember cm
            JOIN FETCH cm.conversation c
            WHERE cm.user.id = :userId
              AND cm.leftAt IS NULL
              AND c.type = com.aistudy.assistant.chat.entity.ConversationType.ADMIN_CLASS
            """)
    List<ConversationMember> findActiveAdminClassMemberships(@Param("userId") Long userId);

    @Query("""
            SELECT new com.aistudy.assistant.chat.dto.ConversationMemberResponse(
                u.id,
                u.fullName,
                u.email,
                u.userCode,
                u.role
            )
            FROM ConversationMember cm
            JOIN cm.user u
            WHERE cm.conversation.id = :conversationId
              AND cm.leftAt IS NULL
              AND u.status = com.aistudy.assistant.identity.entity.UserStatus.ACTIVE
            ORDER BY u.fullName ASC, u.id ASC
            """)
    List<ConversationMemberResponse> findActiveMembersByConversationId(@Param("conversationId") Long conversationId);
}
