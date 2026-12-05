package cl.sportmedics.security.service;

import cl.sportmedics.security.dto.AuthUserResponse;
import cl.sportmedics.security.dto.LoginRequest;
import cl.sportmedics.user.entity.User;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.web.authentication.logout.CookieClearingLogoutHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;
    private final SessionRegistry sessionRegistry;
    private final CurrentUserProvider currentUserProvider;
    private final String sessionCookieName;

    public AuthService(
            AuthenticationManager authenticationManager,
            SecurityContextRepository securityContextRepository,
            SessionRegistry sessionRegistry,
            CurrentUserProvider currentUserProvider,
            @Value("${server.servlet.session.cookie.name:SPORTMEDICS_SESSION}") String sessionCookieName
    ) {
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = securityContextRepository;
        this.sessionRegistry = sessionRegistry;
        this.currentUserProvider = currentUserProvider;
        this.sessionCookieName = sessionCookieName;
    }

    public AuthUserResponse login(
            LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        String normalizedUsername = request.username().trim().toLowerCase();
        Authentication authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(normalizedUsername, request.password())
        );

        HttpSession existingSession = httpRequest.getSession(false);
        if (existingSession != null) {
            sessionRegistry.removeSessionInformation(existingSession.getId());
            existingSession.invalidate();
        }

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);

        HttpSession newSession = httpRequest.getSession(true);
        securityContextRepository.saveContext(context, httpRequest, httpResponse);
        sessionRegistry.registerNewSession(newSession.getId(), authentication.getPrincipal());

        User user = currentUserProvider.getCurrentUser();
        return AuthUserResponse.from(user);
    }

    public void logout(HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        HttpSession session = httpRequest.getSession(false);
        if (session != null) {
            sessionRegistry.removeSessionInformation(session.getId());
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        SecurityContextLogoutHandler logoutHandler = new SecurityContextLogoutHandler();
        logoutHandler.setInvalidateHttpSession(true);
        logoutHandler.setClearAuthentication(true);
        logoutHandler.logout(httpRequest, httpResponse, authentication);

        CookieClearingLogoutHandler cookieClearingHandler = new CookieClearingLogoutHandler(sessionCookieName);
        cookieClearingHandler.logout(httpRequest, httpResponse, authentication);
    }

    public AuthUserResponse getCurrentUser() {
        return AuthUserResponse.from(currentUserProvider.getCurrentUser());
    }
}
