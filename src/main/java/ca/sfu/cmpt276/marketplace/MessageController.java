package ca.sfu.cmpt276.marketplace;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import ca.sfu.cmpt276.marketplace.model.Conversation;
import ca.sfu.cmpt276.marketplace.model.Message;
import ca.sfu.cmpt276.marketplace.model.UserAccount;
import ca.sfu.cmpt276.marketplace.service.ConversationThread;
import ca.sfu.cmpt276.marketplace.service.MessagingException;
import ca.sfu.cmpt276.marketplace.service.MessagingService;

/**
 * Buyer-seller messaging. All routes are under /messages, which SecurityConfig's
 * anyRequest().authenticated() rule already restricts to logged-in users.
 */
@Controller
public class MessageController {

    /** Messages are stored in UTC; show them in Vancouver time. */
    static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter
            .ofPattern("MMM d, h:mm a", Locale.CANADA)
            .withZone(ZoneId.of("America/Vancouver"));

    private final MessagingService messagingService;

    public MessageController(MessagingService messagingService) {
        this.messagingService = messagingService;
    }

    /** US-21: send the seller a message from the listing page. */
    @PostMapping("/messages/contact")
    public String contactSeller(@RequestParam Long listingId,
                                @RequestParam(required = false) String body,
                                Authentication auth,
                                RedirectAttributes redirect) {
        try {
            Conversation conversation = messagingService.contactSeller(listingId, auth.getName(), body);
            redirect.addFlashAttribute("message", "Message sent.");
            return "redirect:/messages/" + conversation.getId();
        } catch (MessagingException e) {
            redirect.addFlashAttribute("contactError", e.getMessage());
            redirect.addFlashAttribute("contactBody", body);
            return "redirect:/listings/" + listingId;
        }
    }

    /** US-22: the Messages inbox with no conversation open. */
    @GetMapping("/messages")
    public String inbox(Authentication auth, Model model) {
        addInbox(model, auth.getName());
        return "messages";
    }

    /** US-22: the Messages inbox with one conversation open on the right. */
    @GetMapping("/messages/{id}")
    public String conversation(@PathVariable Long id, Authentication auth, Model model) {
        // Load the conversation first so outsiders get 403 and missing IDs get 404.
        // Opening it also marks it as read (US-23), before the inbox list is built.
        ConversationThread thread = messagingService.openConversation(id, auth.getName());
        Conversation conversation = thread.conversation();
        UserAccount otherParty = conversation.getBuyer().getEmail().equals(auth.getName())
                ? conversation.getSeller()
                : conversation.getBuyer();

        model.addAttribute("conversation", conversation);
        model.addAttribute("messages", thread.messages());
        model.addAttribute("otherParty", otherParty);
        addInbox(model, auth.getName());
        // CurrentUserAdvice counted unread before this conversation was marked read; refresh the badge.
        model.addAttribute("unreadMessageCount", messagingService.countUnread(auth.getName()));
        return "messages";
    }

    /** US-22: reply inside a conversation. Redirects back so a page refresh doesn't resend. */
    @PostMapping("/messages/{id}/reply")
    public String reply(@PathVariable Long id,
                        @RequestParam(required = false) String body,
                        Authentication auth,
                        RedirectAttributes redirect) {
        try {
            messagingService.reply(id, auth.getName(), body);
        } catch (MessagingException e) {
            redirect.addFlashAttribute("replyError", e.getMessage());
            redirect.addFlashAttribute("replyBody", body);
        }
        return "redirect:/messages/" + id;
    }

    /** US-24: share a meetup spot from the meetup search page into this conversation. */
    @PostMapping("/messages/{id}/suggest-spot")
    public String suggestSpot(@PathVariable Long id,
                              @RequestParam(required = false) String name,
                              @RequestParam(required = false) String address,
                              @RequestParam(required = false) Double latitude,
                              @RequestParam(required = false) Double longitude,
                              Authentication auth,
                              RedirectAttributes redirect) {
        try {
            messagingService.suggestMeetupSpot(id, auth.getName(), name, address, latitude, longitude);
        } catch (MessagingException e) {
            redirect.addFlashAttribute("replyError", e.getMessage());
        }
        return "redirect:/messages/" + id;
    }

    /** US-23: one message as JSON, for the open chat to add without reloading. */
    public record MessageUpdate(Long id, boolean mine, String senderName, String body, String time,
                                String placeName, String placeAddress, String placeMapUrl) {
    }

    /** US-23: the open chat asks for messages newer than the last one it shows, every few seconds. */
    @GetMapping("/messages/{id}/updates")
    @ResponseBody
    public List<MessageUpdate> updates(@PathVariable Long id,
                                       @RequestParam(defaultValue = "0") Long after,
                                       Authentication auth) {
        List<Message> messages = messagingService.getNewMessages(id, auth.getName(), after);
        return messages.stream()
                .map(m -> new MessageUpdate(
                        m.getId(),
                        m.getSender().getEmail().equals(auth.getName()),
                        m.getSender().getFullName(),
                        m.getBody(),
                        TIME_FORMAT.format(m.getSentAt()),
                        m.getPlaceName(),
                        m.getPlaceAddress(),
                        m.getPlaceMapUrl()))
                .toList();
    }

    private void addInbox(Model model, String email) {
        model.addAttribute("inbox", messagingService.getInbox(email));
        model.addAttribute("timeFormat", TIME_FORMAT);
    }
}
