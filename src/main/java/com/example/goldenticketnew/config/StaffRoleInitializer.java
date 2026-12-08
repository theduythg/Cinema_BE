package com.example.goldenticketnew.config;

import com.example.goldenticketnew.model.Role;
import com.example.goldenticketnew.model.RoleName;
import com.example.goldenticketnew.repository.IRoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class StaffRoleInitializer implements ApplicationRunner {
    private final IRoleRepository roleRepository;

    @Override
    public void run(ApplicationArguments args) {
        for (RoleName roleName : RoleName.values()) {
            if (roleRepository.findByName(roleName).isEmpty()) {
                try {
                    roleRepository.saveAndFlush(new Role(roleName));
                } catch (DataIntegrityViolationException e) {
                    // Một tiến trình khác có thể đã thêm vai trò khi khởi động cùng lúc.
                    if (roleRepository.findByName(roleName).isEmpty()) {
                        throw e;
                    }
                }
            }
        }
    }
}
