package ca.sfu.cmpt276.marketplace;

import ca.sfu.cmpt276.marketplace.service.SellerReviewService;
import ca.sfu.cmpt276.marketplace.service.SellerReviewService.ReviewException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class SellerReviewController {
    private final SellerReviewService service;

    public SellerReviewController(SellerReviewService service) {
        this.service = service;
    }

    @GetMapping("/sellers/{id}/reviews")
    public String reviews(@PathVariable Long id, Authentication auth, Model model) {
        model.addAttribute("page", service.getReviews(id, auth == null ? null : auth.getName()));
        return "seller-reviews";
    }

    @PostMapping("/sellers/{id}/reviews")
    public String submit(@PathVariable Long id,
                         @RequestParam(required = false) String rating,
                         @RequestParam(required = false) String comment,
                         Authentication auth, RedirectAttributes redirect) {
        try {
            service.addReview(id, auth.getName(), rating, comment);
            redirect.addFlashAttribute("message", "Review submitted successfully.");
        } catch (ReviewException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        } catch (DataIntegrityViolationException e) {
            // The unique constraint also prevents simultaneous duplicate submissions.
            redirect.addFlashAttribute("error", "Review could not be saved. You may have already reviewed this seller.");
        }
        return "redirect:/sellers/" + id + "/reviews";
    }
}
