package cl.sportmedics.security.dto;

public record CsrfTokenResponse(
        String token,
        String headerName,
        String parameterName
) {
}
