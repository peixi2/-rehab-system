package com.rehab.system.service;

import com.rehab.system.common.BusinessException;
import com.rehab.system.common.RoleConstants;
import com.rehab.system.entity.SysUser;
import com.rehab.system.repository.UserRepository;
import com.rehab.system.security.JwtAuthFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CurrentUserService {

    /**
     * 当前登录用户的数据范围。
     * 非患者角色：patientRole=false，无需按病人过滤；
     * 患者角色：patientRole=true，patientId 为其绑定的病人ID；
     * 患者角色但未绑定病人：patientRole=true 且 patientId=null，此时必须返回空数据，
     * 不能当成"无过滤条件"而返回全部病人数据。
     */
    public record PatientScope(boolean patientRole, Long patientId) {
        public boolean unbound() {
            return patientRole && patientId == null;
        }
    }

    private final UserRepository userRepository;

    public SysUser currentUser(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof JwtAuthFilter.LoginUser loginUser)) {
            throw new BusinessException("未登录");
        }
        return userRepository.findById(loginUser.id())
                .orElseThrow(() -> new BusinessException("账号不存在"));
    }

    public PatientScope patientScope(Authentication authentication) {
        SysUser user = currentUser(authentication);
        boolean patientRole = RoleConstants.PATIENT.equals(user.getRole());
        return new PatientScope(patientRole, patientRole ? user.getPatientId() : null);
    }

    /** 当前用户为患者角色时返回其绑定的病人ID，否则返回 null */
    public Long patientIdIfPatient(Authentication authentication) {
        return patientScope(authentication).patientId();
    }
}
