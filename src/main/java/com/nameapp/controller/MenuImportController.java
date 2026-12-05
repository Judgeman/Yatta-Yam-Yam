package com.nameapp.controller;

import com.nameapp.model.AppUser;
import com.nameapp.model.Item;
import com.nameapp.model.ItemCategory;
import com.nameapp.model.ItemList;
import com.nameapp.model.Weekdays;
import com.nameapp.service.AppUserService;
import com.nameapp.service.MenuAttachmentService;
import com.nameapp.service.OrderService;
import com.nameapp.service.menuimport.MenuImportException;
import com.nameapp.service.menuimport.MenuImportForm;
import com.nameapp.service.menuimport.MenuImportService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Menu import: fill an item list from a PDF, a photo or a restaurant's website.
 * The recognized items are shown for review first and only saved after that.
 */
@Controller
@RequestMapping("/orders/itemlist/{listId}/import")
public class MenuImportController {

    private final MenuImportService menuImportService;
    private final MenuAttachmentService attachmentService;
    private final OrderService orderService;
    private final AppUserService userService;

    public MenuImportController(MenuImportService menuImportService, MenuAttachmentService attachmentService,
                                OrderService orderService, AppUserService userService) {
        this.menuImportService = menuImportService;
        this.attachmentService = attachmentService;
        this.orderService = orderService;
        this.userService = userService;
    }

    @InitBinder
    public void initBinder(WebDataBinder binder) {
        // Large menus have more rows than the default limit of 256
        binder.setAutoGrowCollectionLimit(2000);
    }

    // ── Helper: get current user from cookie ─────────────────────────────────

    private Optional<AppUser> currentUser(HttpServletRequest request) {
        if (request.getCookies() == null) return Optional.empty();
        return Arrays.stream(request.getCookies())
                .filter(c -> "nameapp_user".equals(c.getName()))
                .map(c -> {
                    try {
                        String name = java.net.URLDecoder.decode(c.getValue(), java.nio.charset.StandardCharsets.UTF_8);
                        return userService.findByName(name).orElse(null);
                    } catch (Exception e) { return null; }
                })
                .filter(Objects::nonNull)
                .findFirst();
    }

    /** Only the list's creator may add items to it (same rule as for single items). */
    private Optional<ItemList> ownList(Long listId, AppUser user) {
        return orderService.findItemList(listId)
                .filter(list -> list.getCreator() != null && list.getCreator().getId().equals(user.getId()));
    }

    private String back(Long orderId) {
        return orderId != null ? "redirect:/orders/" + orderId : "redirect:/orders/dashboard";
    }

    private void addPageModel(Model model, AppUser user, ItemList list, Long orderId) {
        model.addAttribute("user", user);
        model.addAttribute("itemList", list);
        model.addAttribute("orderId", orderId);
        model.addAttribute("aiEnabled", menuImportService.isAiEnabled());
        model.addAttribute("weekdayOptions", Weekdays.OPTIONS);
    }

    @GetMapping
    public String importPage(@PathVariable Long listId,
                             @RequestParam(required = false) Long orderId,
                             HttpServletRequest request, Model model) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        Optional<ItemList> list = ownList(listId, user.get());
        if (list.isEmpty()) return back(orderId);

        addPageModel(model, user.get(), list.get(), orderId);
        return "menu-import";
    }

    @PostMapping("/scan")
    public String scan(@PathVariable Long listId,
                       @RequestParam(required = false) MultipartFile file,
                       @RequestParam(required = false) String url,
                       @RequestParam(required = false, defaultValue = "false") boolean keep,
                       @RequestParam(required = false) Long orderId,
                       HttpServletRequest request, Model model) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        Optional<ItemList> list = ownList(listId, user.get());
        if (list.isEmpty()) return back(orderId);

        addPageModel(model, user.get(), list.get(), orderId);
        List<String> existingNames = list.get().getItems().stream().map(Item::getName).toList();
        List<String> existingCategories = list.get().getCategories().stream().map(ItemCategory::getName).toList();
        boolean fromFile = file != null && !file.isEmpty();

        // "Also keep it as the menu": before reading, so the file stays even if reading fails
        // (a photo without the smart recognition can still be looked at behind the book icon)
        if (keep) {
            try {
                MenuAttachmentService.Added kept = fromFile
                        ? attachmentService.addFile(list.get(), file.getBytes(), file.getOriginalFilename(), user.get())
                        : attachmentService.addLink(list.get(), url, null, user.get());
                model.addAttribute("keptMenu", kept);
            } catch (MenuAttachmentService.MenuAttachmentException | java.io.IOException e) {
                model.addAttribute("keptMenuError", e instanceof MenuAttachmentService.MenuAttachmentException
                        ? e.getMessage() : "The file could not be kept as the menu.");
            }
        }

        try {
            model.addAttribute("result", fromFile
                    ? menuImportService.scanUpload(file, existingNames, existingCategories)
                    : menuImportService.scanUrl(url, existingNames, existingCategories));
        } catch (MenuImportException e) {
            model.addAttribute("error", e.getMessage());
        }
        model.addAttribute("url", fromFile ? null : url);
        model.addAttribute("activeTab", fromFile ? "file" : "url");
        return "menu-import";
    }

    @PostMapping("/save")
    public String save(@PathVariable Long listId,
                       @ModelAttribute MenuImportForm form,
                       @RequestParam(required = false) Long orderId,
                       HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        if (ownList(listId, user.get()).isEmpty()) return back(orderId);

        int added = menuImportService.save(listId, form);
        redirect.addFlashAttribute("menuImported", added);
        return back(orderId);
    }
}
