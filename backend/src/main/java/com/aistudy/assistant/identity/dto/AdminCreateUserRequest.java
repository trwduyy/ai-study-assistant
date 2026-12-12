package com.aistudy.assistant.identity.dto;

import com.aistudy.assistant.identity.entity.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminCreateUserRequest {

    @NotBlank(message = "Họ và tên không được để trống")
    @Size(min = 2, max = 150, message = "Họ và tên phải từ 2 đến 150 ký tự")
    private String fullName;

    @NotBlank(message = "Email không được để trống")
    @Email(message = "Email không đúng định dạng")
    @Size(max = 255, message = "Email tối đa 255 ký tự")
    private String email;

    @NotNull(message = "Vai trò không được để trống")
    private UserRole role;

    @Size(max = 100, message = "Mật khẩu tối đa 100 ký tự")
    private String password;

    @Size(max = 50, message = "Mã sinh viên/giảng viên tối đa 50 ký tự")
    private String userCode;

    @Size(max = 50, message = "Lớp hành chính tối đa 50 ký tự")
    private String administrativeClass;
}
