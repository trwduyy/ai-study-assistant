package com.aistudy.assistant.admin.repository;

import com.aistudy.assistant.admin.entity.AdminImport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface AdminImportRepository extends JpaRepository<AdminImport, Long> {
}
