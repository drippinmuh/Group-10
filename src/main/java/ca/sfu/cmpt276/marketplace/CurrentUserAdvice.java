package ca.sfu.cmpt276.marketplace;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import ca.sfu.cmpt276.marketplace.service.MessagingService;

@ControllerAdvice
public class CurrentUserAdvice {

    // ObjectProvider: lightweight @WebMvcTest slices don't create services, so the badge
    // is simply skipped there instead of the whole test context failing to start.
    private final ObjectProvider<MessagingService> messagingService;

    public CurrentUserAdvice(ObjectProvider<MessagingService> messagingService) {
        this.messagingService = messagingService;
    }

    @ModelAttribute
    public void addCurrentUser(Model model) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return;
        }
        model.addAttribute("currentUserEmail", auth.getName());
        model.addAttribute("isAdmin", auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN")));
        // US-23: red badge on the navbar's Messages button
        MessagingService messages = messagingService.getIfAvailable();
        if (messages != null) {
            model.addAttribute("unreadMessageCount", messages.countUnread(auth.getName()));
        }
    }
}
