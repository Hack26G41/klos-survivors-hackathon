package com.klx.learninghub.security;

import com.klx.learninghub.common.ApiException;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import java.util.UUID;

/** Resolves the Caller and re-validates session revocation and current role membership on every request. */
@Component
public class CallerResolver implements HandlerMethodArgumentResolver {
    private final JdbcTemplate jdbc;
    public CallerResolver(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override public boolean supportsParameter(MethodParameter p) { return p.getParameterType() == Caller.class; }

    @Override
    public Object resolveArgument(MethodParameter p, ModelAndViewContainer m, NativeWebRequest r, WebDataBinderFactory f) {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a == null || !(a.getPrincipal() instanceof Jwt jwt)) throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Authentication required");
        UUID user = UUID.fromString(jwt.getSubject());
        UUID sid = UUID.fromString(jwt.getClaimAsString("sid"));
        String role = jwt.getClaimAsString("role");
        Integer ok = jdbc.queryForObject("""
            select count(*) from user_session s join user_role ur on ur.user_id = s.user_id and ur.role = s.role
            join user_account ua on ua.id = s.user_id
            where s.id = ? and s.user_id = ? and s.role = ? and ua.employee_id = ? and s.revoked_at is null and s.expires_at > now()""",
            Integer.class, sid, user, role, UUID.fromString(jwt.getClaimAsString("eid")));
        if (ok == null || ok == 0) throw new ApiException(HttpStatus.UNAUTHORIZED, "SESSION_REVOKED", "Session is no longer valid");
        return new Caller(user, UUID.fromString(jwt.getClaimAsString("eid")), sid, role);
    }
}
