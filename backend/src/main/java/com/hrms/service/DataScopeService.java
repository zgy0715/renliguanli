package com.hrms.service;

import com.hrms.common.SecurityUtil;
import com.hrms.domain.employee.Employee;
import com.hrms.repository.EmployeeRepository;
import com.hrms.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 统一数据范围：
 * - ADMIN / HR：全公司
 * - MANAGER：本人 + 管理链上的直属/下级员工
 * - EMPLOYEE：仅本人
 * 列表、详情、统计、导出、看板均通过本服务取得可访问员工集合，避免只在前端隐藏菜单。
 */
@Service
@RequiredArgsConstructor
public class DataScopeService {

    private final EmployeeRepository employeeRepository;

    public record Scope(boolean unrestricted, Set<Long> employeeIds) {
        public boolean allows(Long employeeId) {
            return unrestricted || (employeeId != null && employeeIds.contains(employeeId));
        }

        public boolean allowsAll() {
            return unrestricted;
        }
    }

    @Transactional(readOnly = true)
    public Scope current() {
        return resolve(SecurityUtil.currentUser());
    }

    @Transactional(readOnly = true)
    public Scope resolve(LoginUser user) {
        if (user == null) return new Scope(false, Set.of());
        if ("ADMIN".equals(user.role()) || "HR".equals(user.role())) {
            return new Scope(true, Set.of());
        }
        if (user.employeeId() == null) {
            return new Scope(false, Set.of());
        }
        if ("EMPLOYEE".equals(user.role())) {
            return new Scope(false, Set.of(user.employeeId()));
        }
        if (!"MANAGER".equals(user.role())) {
            return new Scope(false, Set.of());
        }
        // 主管：本人 + 以本人为根的汇报链（含隔级下级）
        List<Employee> all = employeeRepository.findAll();
        Map<Long, List<Long>> childrenByManager = new HashMap<>();
        for (Employee e : all) {
            if (e.getManagerId() != null) {
                childrenByManager.computeIfAbsent(e.getManagerId(), k -> new ArrayList<>()).add(e.getId());
            }
        }
        Set<Long> ids = new HashSet<>();
        Deque<Long> queue = new ArrayDeque<>();
        ids.add(user.employeeId());
        queue.add(user.employeeId());
        while (!queue.isEmpty()) {
            Long current = queue.poll();
            for (Long child : childrenByManager.getOrDefault(current, List.of())) {
                if (ids.add(child)) queue.add(child);
            }
        }
        return new Scope(false, ids);
    }

    public void assertAllowed(Long employeeId, String message) {
        if (!current().allows(employeeId)) {
            throw new com.hrms.common.BizException(403, message);
        }
    }
}
