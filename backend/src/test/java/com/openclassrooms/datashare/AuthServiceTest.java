package com.openclassrooms.datashare.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.openclassrooms.datashare.dto.LoginRequest;
import com.openclassrooms.datashare.dto.LoginResponse;
import com.openclassrooms.datashare.dto.RegisterRequest;
import com.openclassrooms.datashare.dto.UserResponse;
import com.openclassrooms.datashare.entity.User;
import com.openclassrooms.datashare.exception.EmailAlreadyUsedException;
import com.openclassrooms.datashare.exception.InvalidCredentialsException;
import com.openclassrooms.datashare.mapper.UserMapper;
import com.openclassrooms.datashare.repository.UserRepository;
import com.openclassrooms.datashare.security.JwtService;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final String EMAIL = "lisa@mail.com";
    private static final String PASSWORD = "motdepasse123";
    private static final String HASH = "hash-bcrypt";

    @Mock
    private UserRepository userRepository;
    @Mock
    private UserMapper userMapper;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtService jwtService;
    @InjectMocks
    private AuthService authService;

    private User buildUser() {
        User user = new User();
        user.setEmail(EMAIL);
        user.setPasswordHash(HASH);
        return user;
    }

    @Test
    void register_normalizes_email_and_stores_only_the_password_hash() {
        // A1 - L'email est mis en minuscules sans espaces, et seul le hash du mot de passe est enregistré
        RegisterRequest request = new RegisterRequest("  Lisa@Mail.COM ", PASSWORD);
        User mapped = new User();
        UserResponse expected = new UserResponse(1L, EMAIL, Instant.now());
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(userMapper.toEntity(request)).thenReturn(mapped);
        when(passwordEncoder.encode(PASSWORD)).thenReturn(HASH);
        when(userRepository.save(mapped)).thenReturn(mapped);
        when(userMapper.toResponse(mapped)).thenReturn(expected);

        UserResponse response = authService.register(request);

        assertThat(response).isEqualTo(expected);
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getEmail()).isEqualTo(EMAIL);
        assertThat(captor.getValue().getPasswordHash()).isEqualTo(HASH);
    }

    @Test
    void register_with_existing_email_throws_EmailAlreadyUsedException() {
        // A2 - Un email déjà utilisé (même avec une autre casse) est refusé et rien n'est enregistré
        when(userRepository.existsByEmail(EMAIL)).thenReturn(true);

        assertThrows(EmailAlreadyUsedException.class,
                () -> authService.register(new RegisterRequest("LISA@mail.com", PASSWORD)));
        verify(userRepository, never()).save(any());
    }

    @Test
    void login_with_valid_credentials_returns_token_and_expiration() {
        // A3 - Des identifiants corrects renvoient le token généré et sa durée de validité
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(buildUser()));
        when(passwordEncoder.matches(PASSWORD, HASH)).thenReturn(true);
        when(jwtService.generateToken(EMAIL)).thenReturn("jwt-token");
        when(jwtService.getExpirationMs()).thenReturn(3600000L);

        LoginResponse response = authService.login(new LoginRequest(" LISA@mail.com", PASSWORD));

        assertThat(response.token()).isEqualTo("jwt-token");
        assertThat(response.expiresIn()).isEqualTo(3600000L);
    }

    @Test
    void login_with_wrong_password_throws_InvalidCredentialsException() {
        // A4 - Un mauvais mot de passe est refusé et aucun token n'est généré
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(buildUser()));
        when(passwordEncoder.matches("mauvais", HASH)).thenReturn(false);

        assertThrows(InvalidCredentialsException.class,
                () -> authService.login(new LoginRequest(EMAIL, "mauvais")));
        verify(jwtService, never()).generateToken(anyString());
    }

    @Test
    void login_with_unknown_email_throws_InvalidCredentialsException() {
        // A5 - Un email inconnu est refusé de la même façon, sans même comparer de mot de passe
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        assertThrows(InvalidCredentialsException.class,
                () -> authService.login(new LoginRequest(EMAIL, PASSWORD)));
        verify(passwordEncoder, never()).matches(anyString(), anyString());
        verify(jwtService, never()).generateToken(anyString());
    }
}