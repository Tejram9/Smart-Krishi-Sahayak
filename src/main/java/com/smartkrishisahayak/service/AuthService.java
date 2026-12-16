package com.smartkrishisahayak.service;

import com.smartkrishisahayak.dto.response.UserProfileResponse;
import com.smartkrishisahayak.security.UserPrincipal;

public interface AuthService {
    void logout(UserPrincipal userPrincipal);
    UserProfileResponse getCurrentUserProfile(UserPrincipal userPrincipal);
}
