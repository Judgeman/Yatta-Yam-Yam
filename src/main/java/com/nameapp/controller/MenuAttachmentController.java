package com.nameapp.controller;

import com.nameapp.model.AppUser;
import com.nameapp.model.ItemList;
import com.nameapp.service.AppUserService;
import com.nameapp.service.MenuAttachmentService;
import com.nameapp.service.MenuAttachmentService.MenuAttachmentException;
import com.nameapp.service.OrderService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The restaurant's own menu behind the book icon of an order: upload PDFs and
 * pictures, add links, delete them. Everyone can look; only the list's creator
 * may change it. After each action the order page opens the menu dialog again.
 */
@Controller
@RequestMapping("/orders/itemlist/{listId}/menu")
public class MenuAttachmentController {

    private final MenuAttachmentService attachmentService;
    private final OrderService orderService;
    private final AppUserService userService;

    public MenuAttachmentController(MenuAttachmentService attachmentService, OrderService orderService,
                                    AppUserService userService) {
        this.attachmentService = attachmentService;
        this.orderService = orderService;
        this.userService = userService;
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

    private Optional<ItemList> ownList(Long listId, AppUser user) {
        return orderService.findItemList(listId)
                .filter(list -> list.getCreator() != null && list.getCreator().getId().equals(user.getId()));
    }

    private static String back(Long orderId, RedirectAttributes redirect) {
        if (orderId == null) return "redirect:/orders/dashboard";
        redirect.addFlashAttribute("openMenuModal", true);
        return "redirect:/orders/" + orderId;
    }

    @PostMapping("/files")
    public String uploadFiles(@PathVariable Long listId,
                              @RequestParam(required = false) List<MultipartFile> files,
                              @RequestParam(required = false) Long orderId,
                              HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        Optional<ItemList> list = ownList(listId, user.get());
        if (list.isEmpty()) return back(orderId, redirect);

        MenuAttachmentService.UploadResult result = attachmentService.addFiles(list.get(), files, user.get());
        List<String> notes = new ArrayList<>();
        if (result.getAdded() > 0) notes.add(result.getAdded() == 1 ? "1 file added." : result.getAdded() + " files added.");
        if (result.getDuplicates() > 0) {
            notes.add(result.getDuplicates() == 1 ? "1 file was already there." : result.getDuplicates() + " files were already there.");
        }
        if (notes.isEmpty() && result.getErrors().isEmpty()) notes.add("Please choose a file.");
        redirect.addFlashAttribute("menuNotice", String.join(" ", notes));
        redirect.addFlashAttribute("menuErrors", result.getErrors());
        return back(orderId, redirect);
    }

    @PostMapping("/link")
    public String addLink(@PathVariable Long listId,
                          @RequestParam(required = false) String url,
                          @RequestParam(required = false) String title,
                          @RequestParam(required = false) Long orderId,
                          HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        Optional<ItemList> list = ownList(listId, user.get());
        if (list.isEmpty()) return back(orderId, redirect);

        try {
            MenuAttachmentService.Added added = attachmentService.addLink(list.get(), url, title, user.get());
            redirect.addFlashAttribute("menuNotice", added.isDuplicate() ? "This link was already there." : "Link added.");
        } catch (MenuAttachmentException e) {
            redirect.addFlashAttribute("menuErrors", List.of(e.getMessage()));
        }
        return back(orderId, redirect);
    }

    @PostMapping("/{attachmentId}/delete")
    public String delete(@PathVariable Long listId,
                         @PathVariable Long attachmentId,
                         @RequestParam(required = false) Long orderId,
                         HttpServletRequest request, RedirectAttributes redirect) {
        Optional<AppUser> user = currentUser(request);
        if (user.isEmpty()) return "redirect:/";
        Optional<ItemList> list = ownList(listId, user.get());
        if (list.isEmpty()) return back(orderId, redirect);

        attachmentService.find(attachmentId)
                .filter(a -> a.getItemList().getId().equals(list.get().getId()))
                .ifPresent(attachmentService::delete);
        return back(orderId, redirect);
    }
}
