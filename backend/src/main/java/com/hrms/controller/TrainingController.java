package com.hrms.controller;

import com.hrms.common.ApiResponse;
import com.hrms.common.BizException;
import com.hrms.common.SecurityUtil;
import com.hrms.domain.training.TrainingCourse;
import com.hrms.domain.training.TrainingRecord;
import com.hrms.repository.TrainingCourseRepository;
import com.hrms.repository.TrainingRecordRepository;
import com.hrms.service.DataScopeService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/training")
@RequiredArgsConstructor
public class TrainingController {

    private final TrainingCourseRepository courseRepository;
    private final TrainingRecordRepository recordRepository;
    private final DataScopeService dataScopeService;

    @GetMapping("/courses")
    public ApiResponse<List<TrainingCourse>> courses() {
        return ApiResponse.ok(courseRepository.findAll());
    }

    /** 学习记录：员工仅可查本人，ADMIN/HR/MANAGER 可按 employeeId 过滤或查全量 */
    @GetMapping("/records")
    public ApiResponse<List<Map<String, Object>>> records(@RequestParam(required = false) Long employeeId) {
        if ("EMPLOYEE".equals(SecurityUtil.currentUser().role())) {
            Long selfId = SecurityUtil.currentUser().employeeId();
            if (selfId == null) throw new BizException(403, "当前账号未绑定员工档案");
            employeeId = selfId;
        }
        List<TrainingRecord> records = (employeeId == null)
                ? recordRepository.findAll()
                : recordRepository.findByEmployeeIdOrderByEnrolledAtDesc(employeeId);
        if ("MANAGER".equals(SecurityUtil.currentUser().role())) {
            DataScopeService.Scope scope = dataScopeService.current();
            records = records.stream().filter(r -> scope.allows(r.getEmployeeId())).collect(Collectors.toList());
        }
        Map<Long, String> courseNames = courseRepository.findAll().stream()
                .collect(Collectors.toMap(TrainingCourse::getId, TrainingCourse::getName, (a, b) -> a));
        List<Map<String, Object>> rows = records.stream().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId());
            m.put("employeeId", r.getEmployeeId());
            m.put("courseName", courseNames.getOrDefault(r.getCourseId(), "-"));
            m.put("status", r.getStatus());
            m.put("progress", r.getProgress());
            m.put("examScore", r.getExamScore());
            m.put("passed", r.getPassed());
            m.put("completedAt", r.getCompletedAt());
            return m;
        }).collect(Collectors.toList());
        return ApiResponse.ok(rows);
    }

    @PostMapping("/courses")
    @PreAuthorize("hasAnyRole('ADMIN','HR')")
    public ApiResponse<TrainingCourse> createCourse(@RequestBody TrainingCourse course) {
        course.setCreatedAt(LocalDateTime.now());
        return ApiResponse.ok(courseRepository.save(course));
    }
}
