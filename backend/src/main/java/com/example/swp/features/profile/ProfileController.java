package com.example.swp.features.profile;

import com.example.swp.common.ApiResponse;
import com.example.swp.features.profile.dto.request.UpdateProfileRequest;
import com.example.swp.features.profile.dto.response.ProfileResponse;
import com.example.swp.features.user.UserService;
import com.example.swp.features.user.dto.UserResponse;
import com.example.swp.features.user.dto.request.ChangePasswordRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * All "current user" profile endpoints under /api/v1/profile.
 */
@RestController
@RequestMapping("/api/v1/profile")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class ProfileController {

    private final ProfileService profileService;
    private final UserService userService;

    /** Full user info (role, approval state, ...) of the logged-in user. */
    @GetMapping
    public ResponseEntity<ApiResponse<UserResponse>> getMyAccount() {
        UserResponse response = userService.getMyProfile();
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PutMapping
    public ResponseEntity<ApiResponse<UserResponse>> updateMyAccount(
            @Valid @RequestBody com.example.swp.features.user.dto.request.UpdateProfileRequest request) {
        UserResponse response = userService.updateProfile(request);
        return ResponseEntity.ok(ApiResponse.success(response, "Profile updated successfully."));
    }

    /** Editable profile fields (used by the Profile page). */
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<ProfileResponse>> getMyProfile() {
        ProfileResponse response = profileService.getMyProfile();
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PutMapping("/me")
    public ResponseEntity<ApiResponse<ProfileResponse>> updateMyProfile(@Valid @RequestBody UpdateProfileRequest request) {
        ProfileResponse response = profileService.updateMyProfile(request);
        return ResponseEntity.ok(ApiResponse.success(response, "Profile updated successfully."));
    }

    @PutMapping("/change-password")
    public ResponseEntity<ApiResponse<Void>> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        userService.changePassword(request);
        return ResponseEntity.ok(ApiResponse.success(null, "Password changed successfully."));
    }
}
