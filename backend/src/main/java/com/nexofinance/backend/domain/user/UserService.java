package com.nexofinance.backend.domain.user;

import com.nexofinance.backend.domain.user.dto.RegisterUserRequestDTO;
import com.nexofinance.backend.domain.user.dto.ChangePasswordRequestDTO;
import com.nexofinance.backend.domain.user.dto.ProfileResponseDTO;
import com.nexofinance.backend.domain.user.dto.UpdateProfileRequestDTO;
import com.nexofinance.backend.domain.user.dto.UserResponseDTO;
import com.nexofinance.backend.domain.auth.exception.InvalidPasswordException;
import com.nexofinance.backend.domain.user.exception.EmailAlreadyExistsException;
import com.nexofinance.backend.domain.user.exception.UserNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public UserResponseDTO register(RegisterUserRequestDTO requestDTO) {
        String email = requestDTO.email().trim().toLowerCase();

        if (userRepository.existsByEmail(email)) {
            throw new EmailAlreadyExistsException(email);
        }

        User user = User.builder()
                .name(requestDTO.name().trim())
                .email(email)
                .passwordHash(passwordEncoder.encode(requestDTO.password()))
                .build();

        User savedUser = userRepository.save(user);

        return UserResponseDTO.fromEntity(savedUser);
    }

    @Transactional(readOnly = true)
    public ProfileResponseDTO getProfile(Long userId) {
        return ProfileResponseDTO.fromEntity(findActive(userId));
    }

    @Transactional
    public ProfileResponseDTO updateProfile(Long userId, UpdateProfileRequestDTO requestDTO) {
        User user = findActive(userId);
        user.setName(requestDTO.name().trim());
        return ProfileResponseDTO.fromEntity(userRepository.save(user));
    }

    /** Quem tem senha precisa informar a atual; quem só entrou com o Google cria a primeira. */
    @Transactional
    public void changePassword(Long userId, ChangePasswordRequestDTO requestDTO) {
        User user = findActive(userId);
        if (user.getPasswordHash() != null) {
            String current = requestDTO.currentPassword();
            if (current == null || current.isEmpty() || !passwordEncoder.matches(current, user.getPasswordHash())) {
                throw new InvalidPasswordException("A senha atual está incorreta.");
            }
            if (passwordEncoder.matches(requestDTO.newPassword(), user.getPasswordHash())) {
                throw new InvalidPasswordException("A nova senha não pode ser igual à atual.");
            }
        }
        user.setPasswordHash(passwordEncoder.encode(requestDTO.newPassword()));
        userRepository.save(user);
    }

    private User findActive(Long userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        if (!Boolean.TRUE.equals(user.getActive())) {
            throw new UserNotFoundException(userId);
        }
        return user;
    }
}
