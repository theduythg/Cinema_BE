package com.example.goldenticketnew.payload.resquest;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import javax.validation.constraints.Email;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class SignUpRequest {
    @NotBlank(message = "Họ và tên không được để trống")
    @Size(min = 2, max = 40, message = "Họ và tên phải từ 2 đến 40 ký tự")
    private String name;

    @NotBlank(message = "Tên tài khoản không được để trống")
    @Size(min = 3, max = 15, message = "Tên tài khoản phải từ 3 đến 15 ký tự")
    private String username;

    @NotBlank(message = "Email không được để trống")
    @Size(max = 40, message = "Email không được vượt quá 40 ký tự")
    @Email(message = "Email không đúng định dạng")
    private String email;

    @NotBlank(message = "Mật khẩu không được để trống")
    @Size(min = 6, max = 50, message = "Mật khẩu phải từ 6 đến 50 ký tự")
    private String password;
}