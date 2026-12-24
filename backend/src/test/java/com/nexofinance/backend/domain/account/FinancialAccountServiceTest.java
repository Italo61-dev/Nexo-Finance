package com.nexofinance.backend.domain.account;

import com.nexofinance.backend.domain.account.dto.FinancialAccountRequestDTO;
import com.nexofinance.backend.domain.account.dto.FinancialAccountResponseDTO;
import com.nexofinance.backend.domain.account.exception.FinancialAccountAlreadyExistsException;
import com.nexofinance.backend.domain.account.exception.FinancialAccountNotFoundException;
import com.nexofinance.backend.domain.user.Role;
import com.nexofinance.backend.domain.user.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FinancialAccountServiceTest {

    @Mock
    private FinancialAccountRepository financialAccountRepository;

    @Mock
    private com.nexofinance.backend.domain.pot.AccountPotRepository potRepository;

    @Mock
    private com.nexofinance.backend.domain.card.CreditCardRepository creditCardRepository;

    @InjectMocks
    private FinancialAccountService financialAccountService;

    private User user;

    @BeforeEach
    void setUp() {
        user = User.builder()
                .id(1L)
                .name("Usuário")
                .email("usuario@test.com")
                .role(Role.ROLE_USER)
                .active(true)
                .build();
    }

    @Test
    @DisplayName("Lists active accounts by default and includes inactive accounts when requested")
    void shouldFilterAccountsByActiveState() {
        FinancialAccount account = account(10L, user, "Wallet", true);
        when(financialAccountRepository.findActiveByUserIdOrderByName(1L)).thenReturn(List.of(account));
        when(financialAccountRepository.findAllByUserIdOrderByName(1L)).thenReturn(List.of(account));

        assertThat(financialAccountService.listAccounts(1L, false))
                .extracting(FinancialAccountResponseDTO::name)
                .containsExactly("Wallet");
        assertThat(financialAccountService.listAccounts(1L, true))
                .extracting(FinancialAccountResponseDTO::name)
                .containsExactly("Wallet");

        verify(financialAccountRepository).findActiveByUserIdOrderByName(1L);
        verify(financialAccountRepository).findAllByUserIdOrderByName(1L);
    }

    @Test
    @DisplayName("Finds an owned account by ID and hides accounts owned by other users")
    void shouldFindOwnedAccountByIdAndBlockOtherUsers() {
        FinancialAccount account = account(10L, user, "Wallet", true);
        when(financialAccountRepository.findByIdAndUser_Id(10L, 1L)).thenReturn(Optional.of(account));
        when(financialAccountRepository.findByIdAndUser_Id(10L, 2L)).thenReturn(Optional.empty());

        FinancialAccountResponseDTO response = financialAccountService.findById(10L, 1L);
        assertThat(response.id()).isEqualTo(10L);
        assertThat(response.name()).isEqualTo("Wallet");

        assertThatThrownBy(() -> financialAccountService.findById(10L, 2L))
                .isInstanceOf(FinancialAccountNotFoundException.class);
    }

    @Test
    @DisplayName("Creates an account for the authenticated user and normalizes its name and institution")
    void shouldCreateAccountForAuthenticatedUser() {
        FinancialAccountRequestDTO request = new FinancialAccountRequestDTO("  Main account  ", "  Nexo Bank  ", AccountType.CHECKING);
        when(financialAccountRepository.existsByUserIdAndNameIgnoreCase(1L, "Main account")).thenReturn(false);
        when(financialAccountRepository.save(any(FinancialAccount.class))).thenAnswer(invocation -> {
            FinancialAccount saved = invocation.getArgument(0);
            saved.setId(20L);
            return saved;
        });

        FinancialAccountResponseDTO response = financialAccountService.createAccount(request, user);

        assertThat(response.id()).isEqualTo(20L);
        assertThat(response.userId()).isEqualTo(1L);
        assertThat(response.name()).isEqualTo("Main account");
        assertThat(response.institution()).isEqualTo("Nexo Bank");
        assertThat(response.type()).isEqualTo(AccountType.CHECKING);
        assertThat(response.active()).isTrue();
    }

    @Test
    @DisplayName("Accepts an optional institution and converts blank values to null")
    void shouldNormalizeBlankInstitutionToNull() {
        FinancialAccountRequestDTO request = new FinancialAccountRequestDTO("Wallet", "  ", AccountType.WALLET);
        when(financialAccountRepository.existsByUserIdAndNameIgnoreCase(1L, "Wallet")).thenReturn(false);
        when(financialAccountRepository.save(any(FinancialAccount.class))).thenAnswer(invocation -> {
            FinancialAccount saved = invocation.getArgument(0);
            saved.setId(21L);
            return saved;
        });

        assertThat(financialAccountService.createAccount(request, user).institution()).isNull();
    }

    @Test
    @DisplayName("Rejects blank account names")
    void shouldRejectBlankAccountName() {
        FinancialAccountRequestDTO request = new FinancialAccountRequestDTO("   ", null, AccountType.WALLET);

        assertThatThrownBy(() -> financialAccountService.createAccount(request, user))
                .isInstanceOf(IllegalArgumentException.class);
        verify(financialAccountRepository, never()).save(any());
    }

    @Test
    @DisplayName("Rejects duplicate names for the same user")
    void shouldRejectDuplicateNameForSameUser() {
        FinancialAccountRequestDTO request = new FinancialAccountRequestDTO("Wallet", null, AccountType.WALLET);
        when(financialAccountRepository.existsByUserIdAndNameIgnoreCase(1L, "Wallet")).thenReturn(true);

        assertThatThrownBy(() -> financialAccountService.createAccount(request, user))
                .isInstanceOf(FinancialAccountAlreadyExistsException.class);
        verify(financialAccountRepository, never()).save(any());
    }

    @Test
    @DisplayName("Updates only an account owned by the user and preserves name uniqueness")
    void shouldUpdateOwnedAccount() {
        FinancialAccount account = account(30L, user, "Previous account", true);
        FinancialAccountRequestDTO request = new FinancialAccountRequestDTO("  New account  ", "  Bank  ", AccountType.SAVINGS);
        when(financialAccountRepository.findByIdAndUser_Id(30L, 1L)).thenReturn(Optional.of(account));
        when(financialAccountRepository.existsByUserIdAndNameIgnoreCaseAndIdNot(1L, "New account", 30L))
                .thenReturn(false);
        when(financialAccountRepository.saveAndFlush(any(FinancialAccount.class))).thenAnswer(invocation -> invocation.getArgument(0));

        FinancialAccountResponseDTO response = financialAccountService.updateAccount(30L, request, 1L);

        assertThat(response.name()).isEqualTo("New account");
        assertThat(response.institution()).isEqualTo("Bank");
        assertThat(response.type()).isEqualTo(AccountType.SAVINGS);
    }

    @Test
    @DisplayName("Rejects duplicate account name on update")
    void shouldRejectDuplicateNameOnUpdate() {
        FinancialAccount account = account(30L, user, "Previous account", true);
        FinancialAccountRequestDTO request = new FinancialAccountRequestDTO("Existing account", null, AccountType.SAVINGS);
        when(financialAccountRepository.findByIdAndUser_Id(30L, 1L)).thenReturn(Optional.of(account));
        when(financialAccountRepository.existsByUserIdAndNameIgnoreCaseAndIdNot(1L, "Existing account", 30L))
                .thenReturn(true);

        assertThatThrownBy(() -> financialAccountService.updateAccount(30L, request, 1L))
                .isInstanceOf(FinancialAccountAlreadyExistsException.class);

        verify(financialAccountRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Does not reveal another user's account on update, deactivate, or reactivate")
    void shouldTreatAnotherUsersAccountAsNotFound() {
        when(financialAccountRepository.findByIdAndUser_Id(30L, 2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> financialAccountService.updateAccount(
                30L,
                new FinancialAccountRequestDTO("Changed", null, AccountType.OTHER),
                2L
        )).isInstanceOf(FinancialAccountNotFoundException.class);

        assertThatThrownBy(() -> financialAccountService.deactivateAccount(30L, 2L))
                .isInstanceOf(FinancialAccountNotFoundException.class);

        assertThatThrownBy(() -> financialAccountService.reactivateAccount(30L, 2L))
                .isInstanceOf(FinancialAccountNotFoundException.class);

        verify(financialAccountRepository, never()).save(any());
        verify(financialAccountRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Deactivates and reactivates an account without physically deleting it")
    void shouldDeactivateAndReactivateWithoutDeleting() {
        FinancialAccount account = account(40L, user, "Account", true);
        when(financialAccountRepository.findByIdAndUser_Id(40L, 1L)).thenReturn(Optional.of(account));
        when(financialAccountRepository.save(any(FinancialAccount.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(financialAccountRepository.saveAndFlush(any(FinancialAccount.class))).thenAnswer(invocation -> invocation.getArgument(0));

        financialAccountService.deactivateAccount(40L, 1L);
        assertThat(account.getActive()).isFalse();
        FinancialAccountResponseDTO response = financialAccountService.reactivateAccount(40L, 1L);
        assertThat(response.active()).isTrue();

        verify(financialAccountRepository, never()).delete(any());
    }

    @Test
    @DisplayName("Enum values match the database constraints")
    void shouldMatchDatabaseEnumValues() {
        assertThat(AccountType.values()).containsExactly(
                AccountType.CHECKING,
                AccountType.SAVINGS,
                AccountType.CREDIT_CARD,
                AccountType.WALLET,
                AccountType.INVESTMENT,
                AccountType.OTHER
        );
        assertThat(PaymentMethod.values()).containsExactly(
                PaymentMethod.CASH,
                PaymentMethod.PIX,
                PaymentMethod.DEBIT_CARD,
                PaymentMethod.CREDIT_CARD,
                PaymentMethod.BOLETO,
                PaymentMethod.TRANSFER,
                PaymentMethod.OTHER
        );
    }

    private FinancialAccount account(Long id, User owner, String name, boolean active) {
        return FinancialAccount.builder()
                .id(id)
                .user(owner)
                .name(name)
                .type(AccountType.CHECKING)
                .active(active)
                .build();
    }
}
