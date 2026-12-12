package com.aistudy.assistant.identity.service;

import com.aistudy.assistant.identity.dto.AdminCreateUserRequest;
import com.aistudy.assistant.identity.dto.AdminResetPasswordRequest;
import com.aistudy.assistant.identity.dto.AdminUpdateUserRequest;
import com.aistudy.assistant.identity.dto.ChangePasswordRequest;
import com.aistudy.assistant.identity.dto.UpdateProfileRequest;
import com.aistudy.assistant.identity.dto.UpdateUserRoleRequest;
import com.aistudy.assistant.identity.dto.UpdateUserStatusRequest;
import com.aistudy.assistant.identity.dto.UserProfileResponse;
import com.aistudy.assistant.identity.dto.UserSummaryResponse;
import com.aistudy.assistant.identity.entity.UserRole;
import com.aistudy.assistant.identity.entity.UserStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface UserService {

    UserProfileResponse getCurrentUserProfile();

    UserProfileResponse updateCurrentUserProfile(UpdateProfileRequest request, Integer ifMatchVersion);

    void changePassword(ChangePasswordRequest request);

    Page<UserSummaryResponse> getUsers(UserRole role, UserStatus status, String administrativeClass, String keyword, Pageable pageable);

    List<String> listAdministrativeClasses();

    UserProfileResponse createUser(AdminCreateUserRequest request);

    UserProfileResponse updateUserInfo(Long userId, AdminUpdateUserRequest request, Integer ifMatchVersion);

    void resetUserPassword(Long userId, AdminResetPasswordRequest request);

    UserProfileResponse updateUserRole(Long userId, UpdateUserRoleRequest request, Integer ifMatchVersion);

    UserProfileResponse updateUserStatus(Long userId, UpdateUserStatusRequest request, Integer ifMatchVersion);
}
