package com.nexofinance.backend.domain.user;

import com.nexofinance.backend.domain.user.dto.RegisterUserRequestDTO;
import com.nexofinance.backend.domain.user.dto.ChangePasswordRequestDTO;
import com.nexofinance.backend.domain.user.dto.ProfileResponseDTO;
import com.nexofinance.backend.domain.user.dto.UpdateProfileRequestDTO;
import com.nexofinance.backend.domain.auth.exception.InvalidPasswordException;
import com.nexofinance.backend.domain.user.dto.UserResponseDTO;
import com.nexofinance.backend.domain.user.exception.EmailAlreadyExistsException;
import com.nexofinance.backend.domain.user.exception.UserNotFoundException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private UserService userService;

    @Test
    @DisplayName("Deve cadastrar um novo usuário com sucesso e senha criptografada")
    void shouldRegisterNewUserSuccessfully() {
        RegisterUserRequestDTO requestDTO = new RegisterUserRequestDTO(
                "Ítalo Sousa",
                "Italo@Example.com",
                "Password123!"
        );

        when(userRepository.existsByEmail("italo@example.com")).thenReturn(false);
        when(passwordEncoder.encode("Password123!")).thenReturn("encoded_hash");

        User savedUser = User.builder()
                .id(1L)
                .name("Ítalo Sousa")
                .email("italo@example.com")
                .passwordHash("encoded_hash")
                .active(true)
                .build();

        when(userRepository.save(any(User.class))).thenReturn(savedUser);

        UserResponseDTO responseDTO = userService.register(requestDTO);

        assertThat(responseDTO).isNotNull();
        assertThat(responseDTO.id()).isEqualTo(1L);
        assertThat(responseDTO.name()).isEqualTo("Ítalo Sousa");
        assertThat(responseDTO.email()).isEqualTo("italo@example.com");
        assertThat(responseDTO.active()).isTrue();

        verify(userRepository).existsByEmail("italo@example.com");
        verify(passwordEncoder).encode("Password123!");
        verify(userRepository).save(any(User.class));
    }

    @Test
    @DisplayName("Deve lançar EmailAlreadyExistsException quando o e-mail já estiver cadastrado")
    void shouldThrowExceptionWhenEmailExistsOnRegistration() {
        RegisterUserRequestDTO requestDTO = new RegisterUserRequestDTO(
                "Existing User",
                "existing@example.com",
                "Password123!"
        );

        when(userRepository.existsByEmail("existing@example.com")).thenReturn(true);

        assertThatThrownBy(() -> userService.register(requestDTO))
                .isInstanceOf(EmailAlreadyExistsException.class)
                .hasMessage("Já existe um usuário cadastrado com o e-mail 'existing@example.com'");

        verify(passwordEncoder, never()).encode(anyString());
        verify(userRepository, never()).save(any(User.class));
    }

    // --- PERFIL (#136) ---

    private User withPassword(String hash) {
        return User.builder().id(7L).name("Ana").email("ana@nexo.com").passwordHash(hash).active(true).build();
    }

    @Test
    @DisplayName("Troca a senha quando a atual confere")
    void shouldChangePasswordWithCurrent() {
        User user = withPassword("hash-antigo");
        when(userRepository.findById(7L)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Atual@123", "hash-antigo")).thenReturn(true);
        when(passwordEncoder.matches("Nova@1234", "hash-antigo")).thenReturn(false);
        when(passwordEncoder.encode("Nova@1234")).thenReturn("hash-novo");

        userService.changePassword(7L, new ChangePasswordRequestDTO("Atual@123", "Nova@1234"));

        assertThat(user.getPasswordHash()).isEqualTo("hash-novo");
        verify(userRepository).save(user);
    }

    @Test
    @DisplayName("Não troca a senha sem a atual, com a atual errada ou repetindo a mesma")
    void shouldRejectWrongCurrentPassword() {
        User user = withPassword("hash-antigo");
        when(userRepository.findById(7L)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Errada@123", "hash-antigo")).thenReturn(false);
        when(passwordEncoder.matches("Atual@123", "hash-antigo")).thenReturn(true);

        assertThatThrownBy(() -> userService.changePassword(7L, new ChangePasswordRequestDTO(null, "Nova@1234")))
                .isInstanceOf(InvalidPasswordException.class).hasMessage("A senha atual está incorreta.");
        assertThatThrownBy(() -> userService.changePassword(7L, new ChangePasswordRequestDTO("Errada@123", "Nova@1234")))
                .isInstanceOf(InvalidPasswordException.class).hasMessage("A senha atual está incorreta.");
        assertThatThrownBy(() -> userService.changePassword(7L, new ChangePasswordRequestDTO("Atual@123", "Atual@123")))
                .isInstanceOf(InvalidPasswordException.class).hasMessage("A nova senha não pode ser igual à atual.");
        assertThat(user.getPasswordHash()).isEqualTo("hash-antigo");
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("Quem só entrou com o Google cria a primeira senha sem informar a atual")
    void shouldCreateFirstPasswordForGoogleUser() {
        User user = withPassword(null);
        when(userRepository.findById(7L)).thenReturn(Optional.of(user));
        when(passwordEncoder.encode("Nova@1234")).thenReturn("hash-novo");

        userService.changePassword(7L, new ChangePasswordRequestDTO(null, "Nova@1234"));

        assertThat(user.getPasswordHash()).isEqualTo("hash-novo");
    }

    @Test
    @DisplayName("Muda só o nome, sem espaços nas pontas; o e-mail continua")
    void shouldUpdateOnlyName() {
        User user = withPassword("h");
        when(userRepository.findById(7L)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);

        ProfileResponseDTO profile = userService.updateProfile(7L, new UpdateProfileRequestDTO("  Ana Lima  "));

        assertThat(profile.name()).isEqualTo("Ana Lima");
        assertThat(profile.email()).isEqualTo("ana@nexo.com");
        assertThat(profile.hasPassword()).isTrue();
    }

    @Test
    @DisplayName("Conta desativada não abre o perfil")
    void shouldRejectInactiveUser() {
        User user = withPassword("h");
        user.setActive(false);
        when(userRepository.findById(7L)).thenReturn(Optional.of(user));
        assertThatThrownBy(() -> userService.getProfile(7L)).isInstanceOf(UserNotFoundException.class);
    }
}
