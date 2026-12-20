package com.hrms.service;

import com.hrms.common.PageResult;
import com.hrms.common.SecurityUtil;
import com.hrms.common.WebUtil;
import com.hrms.domain.system.OperationLog;
import com.hrms.repository.OperationLogRepository;
import com.hrms.security.LoginUser;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 真实操作审计：写入只追加的操作日志（独立事务，业务回滚也保留失败尝试），
 * 并对手机号、证件号、邮箱、凭据等敏感内容做脱敏。
 */
@Service
@RequiredArgsConstructor
public class AuditService {

    private final OperationLogRepository logRepository;

    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(1[3-9]\\d)\\d{4}(\\d{4})(?!\\d)");
    private static final Pattern ID_CARD = Pattern.compile("(?<!\\d)(\\d{4})\\d{10}(\\d{3}[0-9Xx])(?!\\d)");
    private static final Pattern EMAIL = Pattern.compile("([\\w.+-])[\\w.+-]*@([\\w.-]+)");
    private static final Pattern PASSWORD = Pattern.compile("(?i)\\b(password|pwd)\\s*[=:：]\\s*\\S+");
    private static final Pattern BANK_CARD = Pattern.compile("(?<!\\d)(\\d{4})\\d{8,11}(\\d{4})(?!\\d)");

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String module, String action, String description) {
        record(module, action, description, null, "SUCCESS");
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String module, String action, String description, Long targetId, String result) {
        Long operatorId = null;
        String operatorName = "系统";
        try {
            LoginUser user = SecurityUtil.currentUser();
            operatorId = user.id();
            operatorName = StringUtils.hasText(user.displayName()) ? user.displayName() : user.username();
        } catch (Exception ignored) {
            // 未登录场景（如登录失败、限流）由调用方指定匿名操作人
        }
        insert(operatorId, operatorName, module, action, description, targetId, result);
    }

    /** 记录未登录场景（登录失败/限流），只保留用户名，不记录密码 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordAnonymous(String username, String module, String action, String description, String result) {
        insert(null, StringUtils.hasText(username) ? truncate(username, 64) : "匿名", module, action,
                description, null, result);
    }

    /** 指定操作人（登录场景尚未写入安全上下文时使用） */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordAs(Long operatorId, String operatorName, String module, String action,
                         String description, Long targetId, String result) {
        insert(operatorId, StringUtils.hasText(operatorName) ? operatorName : "系统", module, action,
                description, targetId, result);
    }

    private void insert(Long operatorId, String operatorName, String module, String action,
                        String description, Long targetId, String result) {
        OperationLog log = new OperationLog();
        log.setOperatorId(operatorId);
        log.setOperatorName(truncate(operatorName, 128));
        log.setModule(truncate(module, 64));
        log.setAction(truncate(action, 32));
        log.setTargetId(targetId);
        log.setResult(truncate(result, 16));
        log.setDescription(truncate(mask(description), 512));
        log.setIp(truncate(WebUtil.clientIp(), 64));
        log.setCreatedAt(LocalDateTime.now());
        logRepository.save(log);
    }

    /** 条件分页查询：模块 / 操作 / 结果 / 关键字（描述或操作人） */
    @Transactional(readOnly = true)
    public PageResult<OperationLog> search(String module, String action, String keyword, String result,
                                           int page, int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        Specification<OperationLog> spec = (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            if (StringUtils.hasText(module)) ps.add(cb.equal(root.get("module"), module));
            if (StringUtils.hasText(action)) ps.add(cb.equal(root.get("action"), action));
            if (StringUtils.hasText(result)) ps.add(cb.equal(root.get("result"), result));
            if (StringUtils.hasText(keyword)) {
                String k = "%" + keyword.trim() + "%";
                ps.add(cb.or(cb.like(root.get("description"), k), cb.like(root.get("operatorName"), k)));
            }
            return cb.and(ps.toArray(new Predicate[0]));
        };
        Page<OperationLog> pageData = logRepository.findAll(spec,
                PageRequest.of(safePage - 1, safeSize,
                        Sort.by(Sort.Direction.DESC, "createdAt", "id")));
        return new PageResult<>(pageData.getTotalElements(), pageData.getContent());
    }

    public static String mask(String text) {
        if (!StringUtils.hasText(text)) return text;
        String masked = PASSWORD.matcher(text).replaceAll("$1=***");
        masked = PHONE.matcher(masked).replaceAll("$1****$2");
        masked = ID_CARD.matcher(masked).replaceAll("$1**********$2");
        masked = BANK_CARD.matcher(masked).replaceAll("$1********$2");
        masked = EMAIL.matcher(masked).replaceAll("$1***@$2");
        return masked;
    }

    private static String truncate(String text, int max) {
        if (text == null) return null;
        return text.length() <= max ? text : text.substring(0, max);
    }
}
