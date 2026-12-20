package com.hrms.repository;

import com.hrms.domain.system.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    boolean existsByEmployeeId(Long employeeId);

    Optional<User> findByUsername(String username);
}
