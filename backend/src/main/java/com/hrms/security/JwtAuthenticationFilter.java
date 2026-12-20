package com.hrms.security;

import com.hrms.domain.system.User;
import com.hrms.repository.UserRepository;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Objects;

/**
 * JWT 认证过滤器：解析 Token 并注入安全上下文
 */
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final UserRepository userRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (StringUtils.hasText(header) && header.startsWith("Bearer ")) {
            String token = header.substring(7);
            try {
                Claims claims = jwtUtil.parse(token);
                Long uid = claims.get("uid", Long.class);
                Integer tokenVersion = claims.get("tv", Integer.class);
                // 每次请求以数据库当前账号状态为准：停用、改角色、重置密码后旧令牌立即失效
                User user = uid == null ? null : userRepository.findById(uid).orElse(null);
                if (user != null
                        && Integer.valueOf(1).equals(user.getStatus())
                        && user.getRole() != null
                        && Objects.equals(user.getTokenVersion() == null ? 0 : user.getTokenVersion(),
                                          tokenVersion == null ? 0 : tokenVersion)) {
                    String displayName = StringUtils.hasText(user.getDisplayName())
                            ? user.getDisplayName() : user.getUsername();
                    LoginUser loginUser = new LoginUser(user.getId(), user.getUsername(), displayName,
                            user.getRole(), user.getEmployeeId());
                    UsernamePasswordAuthenticationToken authentication =
                            new UsernamePasswordAuthenticationToken(loginUser, null,
                                    List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole())));
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                }
            } catch (Exception ignored) {
                // Token 无效/过期，交由后续认证流程处理
            }
        }
        filterChain.doFilter(request, response);
    }
}
