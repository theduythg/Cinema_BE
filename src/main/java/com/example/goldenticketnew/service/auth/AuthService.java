package com.example.goldenticketnew.service.auth;

import com.example.goldenticketnew.enums.ResponseCode;
import com.example.goldenticketnew.exception.AppException;
import com.example.goldenticketnew.exception.InternalException;
import com.example.goldenticketnew.model.Role;
import com.example.goldenticketnew.model.RoleName;
import com.example.goldenticketnew.model.User;
import com.example.goldenticketnew.payload.resquest.LoginRequest;
import com.example.goldenticketnew.payload.resquest.SignUpRequest;
import com.example.goldenticketnew.repository.IRoleRepository;
import com.example.goldenticketnew.repository.UserRepository;
import com.example.goldenticketnew.security.JwtTokenProvider;
import com.example.goldenticketnew.security.UserPrincipal;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.Collections;

@Service
public class AuthService implements IAuthService {
    @Autowired
    AuthenticationManager authenticationManager;
    @Autowired
    JwtTokenProvider tokenProvider;
    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    IRoleRepository roleRepository;

    @Autowired
    UserRepository userRepository;

    @Override
    public String authenticateUser(LoginRequest loginRequest) {
        try{
            Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                    loginRequest.getUsernameOrEmail(),
                    loginRequest.getPassword()
                )
            );

            // Vô hiệu mật khẩu chung từng được cấp từ giao diện cũ.
            if ("123456".equals(loginRequest.getPassword()) && authentication.getAuthorities().stream()
                    .anyMatch(authority -> authority.getAuthority().equals("ROLE_STAFF"))) {
                throw new InternalException(ResponseCode.LOGIN_FAIL);
            }
            SecurityContextHolder.getContext().setAuthentication(authentication);

            return tokenProvider.generateToken(authentication); //jwt
        } catch (Exception e){
            throw new InternalException(ResponseCode.LOGIN_FAIL);
        }

    }

    @Override
    public URI registerUser(SignUpRequest signUpRequest, RoleName roleName) {
        // Creating user's account
        User user = new User(signUpRequest.getName(), signUpRequest.getUsername(),
            signUpRequest.getEmail(), signUpRequest.getPassword());

        user.setPassword(passwordEncoder.encode(user.getPassword()));

        Role userRole = roleRepository.findByName(roleName)
            .orElseThrow(() -> new AppException("User Role not set."));

        user.setRoles(Collections.singleton(userRole));

        User result = userRepository.save(user);

        //return URI
        return ServletUriComponentsBuilder
            .fromCurrentContextPath().path("/users/{username}")
            .buildAndExpand(result.getUsername()).toUri();
    }

    @Override
    public Boolean changePassword(UserPrincipal currentUser, String newPassword, String oldPassword) {
        User user = userRepository.findById(currentUser.getId()).orElseThrow(() -> new InternalException(ResponseCode.FAILED));
        if (newPassword.length() < 12 && user.getRoles().stream().anyMatch(role -> role.getName() == RoleName.ROLE_STAFF)) {
            throw new AppException("Mật khẩu nhân viên cần ít nhất 12 ký tự.");
        }
        Authentication authentication = authenticationManager.authenticate(
            new UsernamePasswordAuthenticationToken(
                user.getUsername(),
                oldPassword
            )
        );

        if(!authentication.isAuthenticated()){
            throw new AppException(
                "Password invalid");
        }
        if(oldPassword.equals(newPassword)){
            throw new AppException(
                "Password must not be the same as the old password");
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        return true;
    }

    @Override
    public void resetStaffPassword(long staffId, String password) {
        User user = userRepository.findById(staffId).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy nhân viên."));
        boolean isStaff = user.getRoles().stream().anyMatch(role -> role.getName() == RoleName.ROLE_STAFF);
        boolean isAdmin = user.getRoles().stream().anyMatch(role -> role.getName() == RoleName.ROLE_ADMIN);
        if (!isStaff || isAdmin) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chỉ đặt lại mật khẩu cho tài khoản nhân viên.");
        }
        user.setPassword(passwordEncoder.encode(password));
        userRepository.save(user);
    }


}
