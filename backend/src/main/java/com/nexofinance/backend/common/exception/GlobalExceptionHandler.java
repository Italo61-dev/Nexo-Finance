package com.nexofinance.backend.common.exception;

import com.nexofinance.backend.domain.admin.exception.SelfModificationException;
import com.nexofinance.backend.domain.account.exception.FinancialAccountAlreadyExistsException;
import com.nexofinance.backend.domain.account.exception.FinancialAccountInUseException;
import com.nexofinance.backend.domain.account.exception.FinancialAccountNotFoundException;
import com.nexofinance.backend.domain.card.exception.CreditCardNotFoundException;
import com.nexofinance.backend.domain.auth.exception.InvalidCredentialsException;
import com.nexofinance.backend.domain.auth.exception.InvalidPasswordException;
import com.nexofinance.backend.domain.auth.exception.InvalidTokenException;
import com.nexofinance.backend.domain.budget.exception.AlertNotFoundException;
import com.nexofinance.backend.domain.budget.exception.BudgetAlreadyExistsException;
import com.nexofinance.backend.domain.budget.exception.BudgetNotFoundException;
import com.nexofinance.backend.domain.category.exception.CategoryAlreadyExistsException;
import com.nexofinance.backend.domain.category.exception.CategoryInUseException;
import com.nexofinance.backend.domain.category.exception.CategoryNotFoundException;
import com.nexofinance.backend.domain.category.exception.GlobalCategoryModificationException;
import com.nexofinance.backend.domain.category.exception.SubcategoryAlreadyExistsException;
import com.nexofinance.backend.domain.category.exception.SubcategoryNotFoundException;
import com.nexofinance.backend.domain.transaction.exception.TransactionNotFoundException;
import com.nexofinance.backend.domain.user.exception.EmailAlreadyExistsException;
import com.nexofinance.backend.domain.user.exception.UserNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.List;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ErrorResponseDTO> handleInvalidCredentialsException(
            InvalidCredentialsException exception,
            HttpServletRequest request
    ) {
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.UNAUTHORIZED.value(),
                "Unauthorized",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(errorResponseDTO);
    }

    @ExceptionHandler(InvalidTokenException.class)
    public ResponseEntity<ErrorResponseDTO> handleInvalidTokenException(
            InvalidTokenException exception,
            HttpServletRequest request
    ) {
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.BAD_REQUEST.value(),
                "Bad Request",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponseDTO);
    }

    @ExceptionHandler(InvalidPasswordException.class)
    public ResponseEntity<ErrorResponseDTO> handleInvalidPasswordException(
            InvalidPasswordException exception,
            HttpServletRequest request
    ) {
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.BAD_REQUEST.value(),
                "Bad Request",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponseDTO);
    }

    @ExceptionHandler(UserNotFoundException.class)
    public ResponseEntity<ErrorResponseDTO> handleUserNotFoundException(
            UserNotFoundException exception,
            HttpServletRequest request
    ) {
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.NOT_FOUND.value(),
                "Not Found",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorResponseDTO);
    }

    @ExceptionHandler(CategoryNotFoundException.class)
    public ResponseEntity<ErrorResponseDTO> handleCategoryNotFoundException(
            CategoryNotFoundException exception,
            HttpServletRequest request
    ) {
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.NOT_FOUND.value(),
                "Not Found",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorResponseDTO);
    }

    @ExceptionHandler(FinancialAccountNotFoundException.class)
    public ResponseEntity<ErrorResponseDTO> handleFinancialAccountNotFoundException(
            FinancialAccountNotFoundException exception,
            HttpServletRequest request
    ) {
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.NOT_FOUND.value(),
                "Not Found",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorResponseDTO);
    }

    @ExceptionHandler(CreditCardNotFoundException.class)
    public ResponseEntity<ErrorResponseDTO> handleCreditCardNotFoundException(
            CreditCardNotFoundException exception,
            HttpServletRequest request
    ) {
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.NOT_FOUND.value(),
                "Not Found",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorResponseDTO);
    }

    @ExceptionHandler(com.nexofinance.backend.domain.card.exception.InvoiceNotFoundException.class)
    public ResponseEntity<ErrorResponseDTO> handleInvoiceNotFoundException(
            com.nexofinance.backend.domain.card.exception.InvoiceNotFoundException exception,
            HttpServletRequest request
    ) {
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.NOT_FOUND.value(),
                "Not Found",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorResponseDTO);
    }

    @ExceptionHandler(BudgetNotFoundException.class)
    public ResponseEntity<ErrorResponseDTO> handleBudgetNotFoundException(
            BudgetNotFoundException exception,
            HttpServletRequest request
    ) {
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.NOT_FOUND.value(),
                "Not Found",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorResponseDTO);
    }

    @ExceptionHandler(AlertNotFoundException.class)
    public ResponseEntity<ErrorResponseDTO> handleAlertNotFoundException(
            AlertNotFoundException exception,
            HttpServletRequest request
    ) {
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.NOT_FOUND.value(),
                "Not Found",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorResponseDTO);
    }

    @ExceptionHandler(TransactionNotFoundException.class)
    public ResponseEntity<ErrorResponseDTO> handleTransactionNotFoundException(
            TransactionNotFoundException exception,
            HttpServletRequest request
    ) {
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.NOT_FOUND.value(),
                "Not Found",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorResponseDTO);
    }

    @ExceptionHandler(SubcategoryNotFoundException.class)
    public ResponseEntity<ErrorResponseDTO> handleSubcategoryNotFoundException(
            SubcategoryNotFoundException exception,
            HttpServletRequest request
    ) {
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.NOT_FOUND.value(),
                "Not Found",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorResponseDTO);
    }

    @ExceptionHandler(EmailAlreadyExistsException.class)
    public ResponseEntity<ErrorResponseDTO> handleEmailAlreadyExistsException(
            EmailAlreadyExistsException exception,
            HttpServletRequest request
    ) {
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.CONFLICT.value(),
                "Conflict",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(errorResponseDTO);
    }

    @ExceptionHandler(CategoryAlreadyExistsException.class)
    public ResponseEntity<ErrorResponseDTO> handleCategoryAlreadyExistsException(
            CategoryAlreadyExistsException exception,
            HttpServletRequest request
    ) {
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.CONFLICT.value(),
                "Conflict",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(errorResponseDTO);
    }

    @ExceptionHandler(SubcategoryAlreadyExistsException.class)
    public ResponseEntity<ErrorResponseDTO> handleSubcategoryAlreadyExistsException(
            SubcategoryAlreadyExistsException exception,
            HttpServletRequest request
    ) {
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.CONFLICT.value(),
                "Conflict",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(errorResponseDTO);
    }

    @ExceptionHandler(FinancialAccountAlreadyExistsException.class)
    public ResponseEntity<ErrorResponseDTO> handleFinancialAccountAlreadyExistsException(
            FinancialAccountAlreadyExistsException exception,
            HttpServletRequest request
    ) {
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.CONFLICT.value(),
                "Conflict",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(errorResponseDTO);
    }

    @ExceptionHandler(FinancialAccountInUseException.class)
    public ResponseEntity<ErrorResponseDTO> handleFinancialAccountInUseException(
            FinancialAccountInUseException exception,
            HttpServletRequest request
    ) {
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.CONFLICT.value(),
                "Conflict",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(errorResponseDTO);
    }

    @ExceptionHandler(CategoryInUseException.class)
    public ResponseEntity<ErrorResponseDTO> handleCategoryInUseException(
            CategoryInUseException exception,
            HttpServletRequest request
    ) {
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.CONFLICT.value(),
                "Conflict",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(errorResponseDTO);
    }

    @ExceptionHandler(BudgetAlreadyExistsException.class)
    public ResponseEntity<ErrorResponseDTO> handleBudgetAlreadyExistsException(
            BudgetAlreadyExistsException exception,
            HttpServletRequest request
    ) {
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.CONFLICT.value(),
                "Conflict",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(errorResponseDTO);
    }

    @ExceptionHandler(GlobalCategoryModificationException.class)
    public ResponseEntity<ErrorResponseDTO> handleGlobalCategoryModificationException(
            GlobalCategoryModificationException exception,
            HttpServletRequest request
    ) {
        log.warn("Blocked operation on global category/subcategory [{}]: {}", request.getRequestURI(), exception.getMessage());
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.FORBIDDEN.value(),
                "Forbidden",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(errorResponseDTO);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponseDTO> handleValidationException(
            MethodArgumentNotValidException exception,
            HttpServletRequest request
    ) {
        List<ErrorResponseDTO.FieldValidationErrorDTO> fieldErrors = exception.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(fieldError -> new ErrorResponseDTO.FieldValidationErrorDTO(
                        fieldError.getField(),
                        fieldError.getDefaultMessage()
                ))
                .toList();

        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.withValidationErrors(
                HttpStatus.BAD_REQUEST.value(),
                "Bad Request",
                "Erro de validação nos campos informados",
                request.getRequestURI(),
                fieldErrors
        );

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponseDTO);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponseDTO> handleHttpMessageNotReadableException(
            HttpMessageNotReadableException exception,
            HttpServletRequest request
    ) {
        log.warn("Corpo da requisição inválido ou malformado [{}]: {}", request.getRequestURI(), exception.getMessage());
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.BAD_REQUEST.value(),
                "Bad Request",
                "Corpo da requisição inválido ou malformado",
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponseDTO);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponseDTO> handleMethodArgumentTypeMismatchException(
            MethodArgumentTypeMismatchException exception,
            HttpServletRequest request
    ) {
        String paramName = exception.getName();
        String message = String.format("O parâmetro '%s' recebeu um valor com formato inválido", paramName);
        log.warn("Parâmetro inválido na requisição [{}]: {}", request.getRequestURI(), exception.getMessage());
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.BAD_REQUEST.value(),
                "Bad Request",
                message,
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponseDTO);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponseDTO> handleHttpRequestMethodNotSupportedException(
            HttpRequestMethodNotSupportedException exception,
            HttpServletRequest request
    ) {
        String message = String.format("Método HTTP '%s' não é suportado para este endpoint", exception.getMethod());
        log.warn("Método HTTP não suportado [{}]: {}", request.getRequestURI(), exception.getMessage());
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.METHOD_NOT_ALLOWED.value(),
                "Method Not Allowed",
                message,
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).body(errorResponseDTO);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponseDTO> handleDataIntegrityViolationException(
            DataIntegrityViolationException exception,
            HttpServletRequest request
    ) {
        log.warn("Violação de integridade no banco de dados [{}]: {}", request.getRequestURI(), exception.getMessage());
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.CONFLICT.value(),
                "Conflict",
                "Violação de integridade nos dados: recurso já existente ou em conflito",
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(errorResponseDTO);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponseDTO> handleNoResourceFoundException(
            NoResourceFoundException exception,
            HttpServletRequest request
    ) {
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.NOT_FOUND.value(),
                "Not Found",
                "Recurso não encontrado",
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorResponseDTO);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponseDTO> handleAccessDeniedException(
            AccessDeniedException exception,
            HttpServletRequest request
    ) {
        log.warn("Acesso negado para o recurso [{}]: {}", request.getRequestURI(), exception.getMessage());
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.FORBIDDEN.value(),
                "Forbidden",
                "Acesso negado: você não possui permissão para acessar este recurso",
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(errorResponseDTO);
    }

    @ExceptionHandler(SelfModificationException.class)
    public ResponseEntity<ErrorResponseDTO> handleSelfModificationException(
            SelfModificationException exception,
            HttpServletRequest request
    ) {
        log.warn("Tentativa de auto-modificação administrativa inválida [{}]: {}", request.getRequestURI(), exception.getMessage());
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.BAD_REQUEST.value(),
                "Bad Request",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponseDTO);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponseDTO> handleIllegalArgumentException(
            IllegalArgumentException exception,
            HttpServletRequest request
    ) {
        log.warn("Argumento ou parâmetro inválido na requisição [{}]: {}", request.getRequestURI(), exception.getMessage());
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.BAD_REQUEST.value(),
                "Bad Request",
                exception.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponseDTO);
    }

    @ExceptionHandler(org.springframework.data.core.PropertyReferenceException.class)
    public ResponseEntity<ErrorResponseDTO> handlePropertyReferenceException(
            org.springframework.data.core.PropertyReferenceException exception,
            HttpServletRequest request
    ) {
        String message = String.format("Propriedade de ordenação ou consulta inválida: '%s'", exception.getPropertyName());
        log.warn("Propriedade de consulta inexistente [{}]: {}", request.getRequestURI(), exception.getMessage());
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.BAD_REQUEST.value(),
                "Bad Request",
                message,
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponseDTO);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponseDTO> handleGenericException(
            Exception exception,
            HttpServletRequest request
    ) {
        log.error("Erro inesperado ao processar requisição [{}]: ", request.getRequestURI(), exception);
        ErrorResponseDTO errorResponseDTO = ErrorResponseDTO.of(
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                "Internal Server Error",
                "Ocorreu um erro interno no servidor",
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponseDTO);
    }
}
