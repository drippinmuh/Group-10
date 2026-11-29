package ca.sfu.cmpt276.marketplace;

import java.lang.ProcessBuilder.Redirect;
import java.math.BigDecimal;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import org.springframework.ui.Model;
import ca.sfu.cmpt276.marketplace.model.Listing;
import ca.sfu.cmpt276.marketplace.service.ListingService;
import ca.sfu.cmpt276.marketplace.service.FavouriteService;
import org.springframework.security.authentication.AnonymousAuthenticationToken;

import ca.sfu.cmpt276.marketplace.service.ListingException;

@Controller
public class ListingsController {

    private final ListingService service;
    private final FavouriteService favouriteService;

    public ListingsController(ListingService service, FavouriteService favouriteService) {
        this.service = service;
        this.favouriteService = favouriteService;
    }

    @GetMapping("/listings")
    public String listings(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String condition,
            @RequestParam(required = false) String campus,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(required = false) String sort,
            Model model) {

        model.addAttribute("listings", service.sortListings(
        service.searchListings(keyword, category, condition, campus, minPrice, maxPrice),sort));
        model.addAttribute("keyword", keyword);
        model.addAttribute("category", category);
        model.addAttribute("condition", condition);
        model.addAttribute("campus", campus);
        model.addAttribute("minPrice", minPrice);
        model.addAttribute("maxPrice", maxPrice);
        model.addAttribute("sort",sort);

        return "listings";
    }

    @PostMapping("/listings")
    public String create(
                    @RequestParam String title,
                    @RequestParam String description,
                    @RequestParam BigDecimal price,
                    @RequestParam(required = false) String category,
                    @RequestParam(required = false) String condition,
                    @RequestParam(required = false) String campus,
                    @RequestParam(required = false) MultipartFile image,
                    Authentication auth,
                    Model model
    ) 
    {
        String email = auth.getName();

        Listing saved = null;

        try {
             saved = service.createListing(email, title, description, price, category, condition, campus, image);
        } catch (ListingException e) {
            model.addAttribute("error", e.getMessage());
            model.addAttribute("title", title);
            model.addAttribute("description", description);
            model.addAttribute("price", price);
            model.addAttribute("category", category);
            model.addAttribute("condition", condition);
            model.addAttribute("campus", campus);
            return "listing-form";
        }
        return "redirect:/listings/" + saved.getId();
    }

    @GetMapping("/listings/{id}")
    public String details(@PathVariable Long id, Model model, Authentication auth) {
        model.addAttribute("listing", service.getListingById(id));
        boolean loggedIn = auth != null && auth.isAuthenticated()
                && !(auth instanceof AnonymousAuthenticationToken);
        model.addAttribute("isFavourite", loggedIn
                && favouriteService.isFavourite(auth.getName(), id));
        return "listing-details";
    }

    @GetMapping("/listings/new")
    public String createForm(Model model) {
        return "listing-form";
    }

    @GetMapping("/listings/{id}/edit")
    public String editForm(@PathVariable Long id, Authentication auth, Model model) {
        Listing listing = service.getOwnedListing(id, auth.getName());
        return editForm(model, id, null, listing.getTitle(), listing.getDescription(), listing.getPrice(),
                listing.getCategory(), listing.getCondition(), listing.getCampus(), listing.getImageUrl());
    }

    @PostMapping("/listings/{id}/edit")
    public String update(
                    @PathVariable Long id,
                    @RequestParam String title,
                    @RequestParam String description,
                    @RequestParam BigDecimal price,
                    @RequestParam(required = false) String category,
                    @RequestParam(required = false) String condition,
                    @RequestParam(required = false) String campus,
                    @RequestParam(required = false) MultipartFile image,
                    @RequestParam(defaultValue = "false") boolean removeImage,
                    Authentication auth,
                    Model model,
                    RedirectAttributes redirect
    )
    {
        try {
            service.updateListing(id, auth.getName(), title, description, price, category, condition, campus, removeImage, image);
        } catch (ListingException e) {
            String currentImageUrl = service.getOwnedListing(id, auth.getName()).getImageUrl();
            return editForm(model, id, e.getMessage(), title, description, price, category, condition, campus, currentImageUrl);
        }
        redirect.addFlashAttribute("message", "Listing updated.");
        return "redirect:/listings/" + id;
    }

    @PostMapping("/listings/{id}/delete")
    public String delete(@PathVariable Long id, Authentication auth, RedirectAttributes redirect) {
        service.deleteListing(id, auth.getName());
        redirect.addFlashAttribute("message", "Listing deleted.");
        return "redirect:/listings";
    }

    @PostMapping("/listings/{id}/update-status")
    public String updateStatus(@PathVariable Long id, @RequestParam String status, Authentication auth, RedirectAttributes redirect){
        try {
            service.updateListingStatus(id, auth.getName(), status);
        } catch (ListingException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/listings/" + id;
        }
        redirect.addFlashAttribute("message", "Listing status updated.");
        return "redirect:/listings/" + id;
    }

    @GetMapping("/my-listings")
    public String myListings(Authentication auth, Model model) {
        model.addAttribute("listings", service.getUserListings(auth.getName()));
        return "my-listings";
}
    @PostMapping("/admin/listings/{id}/remove")
    public String adminRemove(@PathVariable Long id, RedirectAttributes redirect) {
        service.adminRemoveListing(id);
        redirect.addFlashAttribute("message", "Listing removed by administrator.");
        return "redirect:/listings";
    }




    private static String editForm(Model model, Long id, String error, String title, String description,
                                   BigDecimal price, String category, String condition, String campus, String currentImageUrl) {
        model.addAttribute("listingId", id);
        if (error != null) {
            model.addAttribute("error", error);
        }
        model.addAttribute("title", title);
        model.addAttribute("description", description);
        model.addAttribute("price", price);
        model.addAttribute("category", category);
        model.addAttribute("condition", condition);
        model.addAttribute("campus", campus);
        model.addAttribute("currentImageUrl", currentImageUrl);
        return "listing-form";
    }

}
