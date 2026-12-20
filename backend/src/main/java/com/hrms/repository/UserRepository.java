package com.hrms.repository;

import com.hrms.domain.system.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByUsername(String username);

    boolean existsByUsername(String username);

    Optional<User> findFirstByEmployeeIdOrderByIdAsc(Long employeeId);

    Optional<User> findFirstByRoleAndStatusOrderByIdAsc(String role, Integer status);

    List<User> findByEmployeeId(Long employeeId);

    boolean existsByEmployeeId(Long employeeId);
}
