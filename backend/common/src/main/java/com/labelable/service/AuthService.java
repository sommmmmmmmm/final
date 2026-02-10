package com.labelable.service;

import com.labelable.dto.AuthDTO;
import com.labelable.entity.User;
import com.labelable.repository.UserRepository;
import com.labelable.security.JwtTokenProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;

    @Transactional
    public AuthDTO.LoginResponse login(AuthDTO.LoginRequest request) {
        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));

        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new RuntimeException("비밀번호가 일치하지 않습니다.");
        }

        String token = jwtTokenProvider.createToken(user.getEmail(), user.getRole());

        return AuthDTO.LoginResponse.builder()
                .accessToken(token)
                .userId(user.getId())
                .username(user.getUsername())
                .build();
    }

    @Transactional
    public AuthDTO.RegisterResponse register(AuthDTO.RegisterRequest request) {
        log.debug("회원가입 요청: username={}, email={}", request.getUsername(), request.getEmail());
        
        // ✅ 이메일만 중복 체크 (사용자명은 중복 허용)
        if (userRepository.existsByEmail(request.getEmail())) {
            log.warn("이메일 중복: {}", request.getEmail());
            throw new RuntimeException("이미 존재하는 이메일입니다.");
        }
       
        User user = User.builder()
                .username(request.getUsername())
                .email(request.getEmail())
                .password(passwordEncoder.encode(request.getPassword()))
                .role("USER")
                .build();

        User savedUser = userRepository.save(user);
        log.info("✅ 회원가입 완료: userId={}, username={}", savedUser.getId(), savedUser.getUsername());

        return AuthDTO.RegisterResponse.builder()
                .userId(savedUser.getId())
                .username(savedUser.getUsername())
                .email(savedUser.getEmail())
                .build();
    }

    // ✅ 사용자명 체크는 항상 false 반환 (중복 허용)
    public boolean checkUsername(String username) {
        return false;  // 항상 사용 가능
    }

    public boolean checkEmail(String email) {
        return userRepository.existsByEmail(email);
    }
}