package com.nexchat.security;

import com.nexchat.conversations.ConversationMemberRepository;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.UUID;

@Component
public class StompAuthChannelInterceptor implements ChannelInterceptor {

    private final JwtService jwtService;
    private final CustomUserDetailsService userDetailsService;
    private final ConversationMemberRepository memberRepository;

    public StompAuthChannelInterceptor(
            JwtService jwtService,
            CustomUserDetailsService userDetailsService,
            ConversationMemberRepository memberRepository
    ) {
        this.jwtService = jwtService;
        this.userDetailsService = userDetailsService;
        this.memberRepository = memberRepository;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) return message;

        if (StompCommand.CONNECT.equals(accessor.getCommand())) {
            String authHeader = accessor.getFirstNativeHeader("Authorization");
            if (authHeader == null || !authHeader.startsWith("Bearer ")) {
                throw new MessagingException("Missing Authorization header on STOMP CONNECT");
            }
            String token = authHeader.substring(7);
            if (!jwtService.isValid(token)) {
                throw new MessagingException("Invalid JWT token on STOMP CONNECT");
            }
            UUID userId = jwtService.extractUserId(token);
            UserPrincipal principal = userDetailsService.loadUserById(userId);
            if (!principal.isEnabled()) {
                throw new MessagingException("Account is disabled or blocked");
            }
            accessor.setUser(new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
        } else if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
            String destination = accessor.getDestination();
            Principal user = accessor.getUser();
            if (user == null) {
                throw new MessagingException("Unauthenticated STOMP SUBSCRIBE");
            }
            if (destination != null && destination.startsWith("/topic/conversations/")) {
                String[] parts = destination.split("/");
                if (parts.length >= 4) {
                    try {
                        UUID conversationId = UUID.fromString(parts[3]);
                        UserPrincipal principal = (UserPrincipal) ((UsernamePasswordAuthenticationToken) user).getPrincipal();
                        if (!memberRepository.existsByIdConversationIdAndIdUserId(conversationId, principal.getId())) {
                            throw new MessagingException("Forbidden conversation subscription");
                        }
                    } catch (IllegalArgumentException e) {
                        throw new MessagingException("Invalid conversation id in subscription");
                    }
                }
            } else if (destination != null && destination.startsWith("/topic/users/")) {
                String[] parts = destination.split("/");
                if (parts.length >= 4) {
                    try {
                        UUID targetUserId = UUID.fromString(parts[3]);
                        UserPrincipal principal = (UserPrincipal) ((UsernamePasswordAuthenticationToken) user).getPrincipal();
                        if (!principal.getId().equals(targetUserId)) {
                            throw new MessagingException("Forbidden user queue subscription");
                        }
                    } catch (IllegalArgumentException e) {
                        throw new MessagingException("Invalid user id in subscription");
                    }
                }
            }
        }
        return message;
    }
}
