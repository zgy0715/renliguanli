package com.hrms.controller;

import com.hrms.common.ApiResponse;
import com.hrms.common.SecurityUtil;
import com.hrms.dto.LeaveDecisionRequest;
import com.hrms.service.CertificateService;
import com.hrms.service.LeaveService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * 审批中心（当前承接请假审批，后续可扩展证明/转正/调岗）
 */
@RestController
@RequestMapping("/api/approvals")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','HR','MANAGER')")
public class ApprovalController {

    private final LeaveService leaveService;
    private final CertificateService certificateService;

    @GetMapping("/leaves")
    public ApiResponse<List<Map<String, Object>>> leaves(@RequestParam(required = false) String status) {
        return ApiResponse.ok(leaveService.approvals(SecurityUtil.currentUser(), status));
    }

    @PostMapping("/leaves/{id}/approve")
    public ApiResponse<Map<String, Object>> approve(@PathVariable Long id,
                                                    @Valid @RequestBody(required = false) LeaveDecisionRequest request) {
        String comment = request == null ? null : request.getComment();
        return ApiResponse.ok(leaveService.approve(SecurityUtil.currentUser(), id, comment));
    }

    @PostMapping("/leaves/{id}/reject")
    public ApiResponse<Map<String, Object>> reject(@PathVariable Long id,
                                                   @Valid @RequestBody(required = false) LeaveDecisionRequest request) {
        String comment = request == null ? null : request.getComment();
        return ApiResponse.ok(leaveService.reject(SecurityUtil.currentUser(), id, comment));
    }

    // ==================== 证明审批 ====================

    @GetMapping("/certificates")
    public ApiResponse<List<Map<String, Object>>> certificates(@RequestParam(required = false) String status) {
        return ApiResponse.ok(certificateService.approvals(SecurityUtil.currentUser(), status));
    }

    @PostMapping("/certificates/{id}/approve")
    public ApiResponse<Map<String, Object>> approveCertificate(@PathVariable Long id,
                                                               @Valid @RequestBody(required = false) LeaveDecisionRequest request) {
        String comment = request == null ? null : request.getComment();
        return ApiResponse.ok(certificateService.approve(SecurityUtil.currentUser(), id, comment));
    }

    @PostMapping("/certificates/{id}/reject")
    public ApiResponse<Map<String, Object>> rejectCertificate(@PathVariable Long id,
                                                              @Valid @RequestBody(required = false) LeaveDecisionRequest request) {
        String comment = request == null ? null : request.getComment();
        return ApiResponse.ok(certificateService.reject(SecurityUtil.currentUser(), id, comment));
    }

    @GetMapping("/certificates/{id}/download")
    public ResponseEntity<byte[]> downloadCertificate(@PathVariable Long id) {
        CertificateService.CertificateFile file = certificateService.downloadAdmin(SecurityUtil.currentUser(), id);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(file.filename(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(new MediaType("text", "html", StandardCharsets.UTF_8))
                .body(file.content());
    }
}
