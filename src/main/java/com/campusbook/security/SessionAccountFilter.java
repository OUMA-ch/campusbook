package com.campusbook.security;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * A session remembers the account as it was at the login. This filter compares it with the database
 * at each request of a page: a new role applies at once, and a new password ends the session.
 * The database is shared by all the instances of the application, so none of them has to warn the others.
 *
 * It is not a bean on purpose: Spring Boot would also run it outside of the security filters.
 * It does not run again for the internal forward to /error, which must work without the database.
 */
class SessionAccountFilter extends OncePerRequestFilter {

    private final DatabaseUserDetailsService accounts;
    private final RequestMatcher publicFiles;
    private final SecurityContextRepository sessions = new HttpSessionSecurityContextRepository();
    private final SecurityContextLogoutHandler logout = new SecurityContextLogoutHandler();

    /** @param publicFiles need no account, so they cost no query */
    SessionAccountFilter(DatabaseUserDetailsService accounts, RequestMatcher publicFiles) {
        this.accounts = accounts;
        this.publicFiles = publicFiles;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return publicFiles.matches(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication login = SecurityContextHolder.getContext().getAuthentication();
        if (login != null) {
            check(login, request, response);
        }
        chain.doFilter(request, response);
    }

    /** After the logout the request goes on without an account, so the usual rules lead to the login page. */
    private void check(Authentication login, HttpServletRequest request, HttpServletResponse response) {
        AccountDetails current = find(login.getName());
        if (current == null || !(login.getPrincipal() instanceof AccountDetails atLogin)
                || !current.hasSamePasswordAs(atLogin)) {
            logout.logout(request, response, login);
        } else if (!current.getAuthorities().equals(atLogin.getAuthorities())) {
            changeRole(login, atLogin, current, request, response);
        }
    }

    private AccountDetails find(String email) {
        try {
            return accounts.loadUserByUsername(email);
        } catch (UsernameNotFoundException ex) {
            return null;
        }
    }

    /** Saved in the session, so the error page (which skips this filter) also knows the new role. */
    private void changeRole(Authentication login, AccountDetails atLogin, AccountDetails current,
                            HttpServletRequest request, HttpServletResponse response) {
        current.eraseCredentials();
        // Spring Security adds its own authorities (how the user logged in): only the role is replaced.
        List<GrantedAuthority> authorities = new ArrayList<>(login.getAuthorities());
        authorities.removeAll(atLogin.getAuthorities());
        authorities.addAll(current.getAuthorities());
        UsernamePasswordAuthenticationToken updated =
                UsernamePasswordAuthenticationToken.authenticated(current, null, authorities);
        updated.setDetails(login.getDetails());
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(updated);
        SecurityContextHolder.setContext(context);
        sessions.saveContext(context, request, response);
    }
}
