package com.aistudy.assistant.classroom.repository;

import com.aistudy.assistant.classroom.entity.ClassRole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.query.QueryUtils;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClassMemberRepositoryQueryTest {

    @Test
    @DisplayName("findProjectedActiveMembers enforces OWNER_TEACHER -> CO_TEACHER -> STUDENT priority before joinedAt and id")
    void findProjectedActiveMembers_HasValidRolePriorityOrderBy() throws Exception {
        Method method = ClassMemberRepository.class.getMethod(
                "findProjectedActiveMembers",
                Long.class,
                ClassRole.class,
                Pageable.class
        );
        Query query = method.getAnnotation(Query.class);
        assertNotNull(query);

        String jpql = query.value();
        String normalized = jpql.replaceAll("\\s+", " ").trim();

        int orderByIdx = normalized.indexOf("ORDER BY CASE");
        int ownerIdx = normalized.indexOf("OWNER_TEACHER THEN 0");
        int coIdx = normalized.indexOf("CO_TEACHER THEN 1");
        int elseIdx = normalized.indexOf("ELSE 2 END ASC");
        int joinedAtIdx = normalized.indexOf("cm.joinedAt ASC");
        int idIdx = normalized.indexOf("cm.id ASC");

        assertTrue(orderByIdx > 0, "Expected ORDER BY CASE in JPQL query");
        assertTrue(ownerIdx > orderByIdx && coIdx > ownerIdx && elseIdx > coIdx,
                "Expected OWNER_TEACHER (0) -> CO_TEACHER (1) -> STUDENT/ELSE (2) order");
        assertTrue(joinedAtIdx > elseIdx && idIdx > joinedAtIdx,
                "Expected secondary ordering by cm.joinedAt ASC, cm.id ASC after role priority");
        assertFalse(query.countQuery().toUpperCase().contains("ORDER BY"),
                "countQuery must not contain ORDER BY");
        assertEquals("cm", QueryUtils.detectAlias(jpql));
    }

    @Test
    @DisplayName("toPageOnly strips sort orders while keeping page and size or unpaged")
    void toPageOnly_NormalizesSort() {
        assertEquals(Pageable.unpaged(), ClassMemberRepository.toPageOnly(null));
        assertEquals(Pageable.unpaged(), ClassMemberRepository.toPageOnly(Pageable.unpaged()));

        Pageable unsorted = PageRequest.of(1, 20);
        assertSame(unsorted, ClassMemberRepository.toPageOnly(unsorted));

        Pageable sorted = PageRequest.of(2, 15, Sort.by(Sort.Direction.ASC, "joinedAt"));
        Pageable normalized = ClassMemberRepository.toPageOnly(sorted);
        assertEquals(2, normalized.getPageNumber());
        assertEquals(15, normalized.getPageSize());
        assertTrue(normalized.getSort().isUnsorted());
    }
}
