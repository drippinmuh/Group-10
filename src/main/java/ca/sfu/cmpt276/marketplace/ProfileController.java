package ca.sfu.cmpt276.marketplace;

import ca.sfu.cmpt276.marketplace.service.ProfileException;
import ca.sfu.cmpt276.marketplace.service.UserAccountService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class ProfileController {

    private final UserAccountService service;

    public ProfileController(UserAccountService service) {
        this.service = service;
    }

    @GetMapping("/profile")
    public String profile(Authentication auth, Model model) {
        model.addAttribute("user", service.findByEmail(auth.getName()));
        model.addAttribute("campuses", UserAccountService.CAMPUSES);
        return "profile";
    }

    @PostMapping("/profile")
    public String update(@RequestParam String fullName,
                         @RequestParam(required = false) String campus,
                         Authentication auth, Model model, RedirectAttributes redirect) {
        try {
            service.updateProfile(auth.getName(), fullName, campus);
        } catch (ProfileException e) {
            model.addAttribute("user", service.findByEmail(auth.getName()));
            model.addAttribute("campuses", UserAccountService.CAMPUSES);
            model.addAttribute("error", e.getMessage());
            return "profile";
        }
        redirect.addFlashAttribute("message", "Profile updated.");
        return "redirect:/profile";
    }
}
