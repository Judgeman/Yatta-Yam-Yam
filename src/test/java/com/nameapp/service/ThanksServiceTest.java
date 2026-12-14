package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.FoodOrder;
import com.nameapp.model.Item;
import com.nameapp.model.OrderThanks;
import com.nameapp.model.SelectionItem;
import com.nameapp.model.UserOrderSelection;
import com.nameapp.repository.*;
import com.nameapp.service.ThanksService.ThanksGroup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** "Say thanks": who is thanked, who may thank, and the card the thanked people get. */
class ThanksServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 5, 12, 0);

    private OrderThanksRepository thanksRepo;
    private UserOrderSelectionRepository selectionRepo;
    private AppUserRepository userRepo;
    private ThanksService service;

    private AppUser otto;
    private AppUser nik;
    private AppUser paula;
    private AppUser lea;
    private FoodOrder order;

    @BeforeEach
    void setUp() {
        thanksRepo = mock(OrderThanksRepository.class);
        selectionRepo = mock(UserOrderSelectionRepository.class);
        userRepo = mock(AppUserRepository.class);
        OrderService orderService = new OrderService(mock(FoodOrderRepository.class), mock(ItemListRepository.class),
                mock(ItemRepository.class), selectionRepo, mock(SelectionItemRepository.class),
                mock(PaymentEventRepository.class));
        service = new ThanksService(thanksRepo, selectionRepo, userRepo, orderService);

        otto = user(1L, "Otto");
        nik = user(2L, "Nik");
        paula = user(3L, "Paula");
        lea = user(4L, "Lea");
        order = order(20L, otto, FoodOrder.OrderStatus.CLOSED);
    }

    private static AppUser user(Long id, String name) {
        AppUser user = new AppUser(name);
        user.setId(id);
        return user;
    }

    private static FoodOrder order(Long id, AppUser creator, FoodOrder.OrderStatus status) {
        FoodOrder order = new FoodOrder();
        order.setId(id);
        order.setCreator(creator);
        order.setStatus(status);
        order.setOrderDate(LocalDate.of(2026, 12, 4));
        order.setPlaceName("Pizzeria Roma");
        return order;
    }

    private static UserOrderSelection selection(FoodOrder order, AppUser user, boolean withDish) {
        UserOrderSelection sel = new UserOrderSelection();
        sel.setOrder(order);
        sel.setUser(user);
        if (withDish) {
            Item pizza = new Item();
            pizza.setName("Pizza Margherita");
            pizza.setPrice(new BigDecimal("8.50"));
            SelectionItem si = new SelectionItem();
            si.setItem(pizza);
            si.setQuantity(1);
            si.setSelection(sel);
            sel.getItems().add(si);
        }
        return sel;
    }

    private static OrderThanks thanks(FoodOrder order, AppUser from, LocalDateTime at) {
        OrderThanks t = new OrderThanks(order, from);
        t.setCreatedAt(at);
        return t;
    }

    // ── Who is thanked ────────────────────────────────────────────────────────

    @Test
    void theCreatorIsThankedAndWhoeverAdvancedTheMoney() {
        assertEquals(List.of("Otto"), ThanksService.recipientsOf(order));

        order.setPaidByName(" Nik ");
        assertEquals(List.of("Otto", "Nik"), ThanksService.recipientsOf(order));

        // The creator who also paid is thanked once
        order.setPaidByName("otto");
        assertEquals(List.of("Otto"), ThanksService.recipientsOf(order));
    }

    @Test
    void whoeverPhonedItThroughIsThankedToo() {
        order.setCaller(paula);
        assertEquals(List.of("Otto", "Paula"), ThanksService.recipientsOf(order));

        // Creator, caller and payee: the order of the work
        order.setPaidByName("Nik");
        assertEquals(List.of("Otto", "Paula", "Nik"), ThanksService.recipientsOf(order));
        assertEquals(List.of("Otto", "Nik"), ThanksService.recipientsFor(order, paula));
        assertTrue(ThanksService.isRecipient(order, paula));

        // Whoever called and paid is thanked once
        order.setPaidByName("PAULA");
        assertEquals(List.of("Otto", "Paula"), ThanksService.recipientsOf(order));

        // The creator who called himself is thanked once
        order.setPaidByName(null);
        order.setCaller(otto);
        assertEquals(List.of("Otto"), ThanksService.recipientsOf(order));
    }

    @Test
    void nobodyThanksThemselves() {
        order.setPaidByName("Nik");
        assertEquals(List.of("Nik"), ThanksService.recipientsFor(order, otto));
        assertEquals(List.of("Otto"), ThanksService.recipientsFor(order, nik));
        assertEquals(List.of("Otto", "Nik"), ThanksService.recipientsFor(order, paula));

        assertTrue(ThanksService.isRecipient(order, otto));
        assertTrue(ThanksService.isRecipient(order, user(9L, "NIK")));
        assertFalse(ThanksService.isRecipient(order, paula));
    }

    @Test
    void namesReadLikeASentence() {
        assertEquals("", ThanksService.namesLabel(List.of()));
        assertEquals("Otto", ThanksService.namesLabel(List.of("Otto")));
        assertEquals("Otto and Nik", ThanksService.namesLabel(List.of("Otto", "Nik")));
        assertEquals("Anna, Ben and Carl", ThanksService.namesLabel(List.of("Anna", "Ben", "Carl")));
    }

    // ── Saying thanks ─────────────────────────────────────────────────────────

    @Test
    void onlyThoseWhoAteAlongMayThankOnceTheOrderIsPlaced() {
        UserOrderSelection mine = selection(order, paula, true);
        assertTrue(service.mayThank(order, mine, paula));

        // Not while the order is still open
        assertFalse(service.mayThank(order(21L, otto, FoodOrder.OrderStatus.OPEN), mine, paula));
        // Ordered and archived orders are fine
        assertTrue(service.mayThank(order(22L, otto, FoodOrder.OrderStatus.ORDERED), mine, paula));
        assertTrue(service.mayThank(order(23L, otto, FoodOrder.OrderStatus.ARCHIVED), mine, paula));
        // Without a dish or without a selection: didn't eat along
        assertFalse(service.mayThank(order, selection(order, paula, false), paula));
        assertFalse(service.mayThank(order, null, paula));
    }

    @Test
    void theCreatorWhoPaidHimselfHasNobodyToThank() {
        assertFalse(service.mayThank(order, selection(order, otto, true), otto));

        // With someone else having advanced the money, the creator can thank them
        order.setPaidByName("Nik");
        assertTrue(service.mayThank(order, selection(order, otto, true), otto));
    }

    @Test
    void theCreatorCanThankWhoeverPhonedForHim() {
        order.setCaller(paula);
        assertTrue(service.mayThank(order, selection(order, otto, true), otto));
        assertEquals(List.of("Paula"), ThanksService.recipientsFor(order, otto));

        // And the caller who ate along thanks the creator
        assertTrue(service.mayThank(order, selection(order, paula, true), paula));
    }

    @Test
    void thanksAreSavedOncePerPersonAndOrder() {
        when(selectionRepo.findByOrderAndUser(order, paula)).thenReturn(Optional.of(selection(order, paula, true)));

        assertTrue(service.thank(order, paula));
        verify(thanksRepo).save(any(OrderThanks.class));

        when(thanksRepo.existsByOrderAndUser(order, paula)).thenReturn(true);
        assertFalse(service.thank(order, paula));
        verify(thanksRepo, times(1)).save(any(OrderThanks.class));
    }

    @Test
    void thanksFromSomeoneWhoDidNotEatAlongAreIgnored() {
        when(selectionRepo.findByOrderAndUser(order, lea)).thenReturn(Optional.empty());
        assertFalse(service.thank(order, lea));
        verify(thanksRepo, never()).save(any());
    }

    // ── The card on the dashboard ─────────────────────────────────────────────

    @Test
    void theCardGroupsThanksPerOrderNewestFirst() {
        FoodOrder older = order(30L, otto, FoodOrder.OrderStatus.CLOSED);
        when(thanksRepo.findByCreatedAtAfterOrderByCreatedAtAscIdAsc(NOW.minusDays(ThanksService.CARD_DAYS)))
                .thenReturn(List.of(
                        thanks(older, paula, NOW.minusDays(3)),
                        thanks(order, paula, NOW.minusDays(2)),
                        thanks(older, lea, NOW.minusDays(2).plusHours(1)),
                        thanks(order, nik, NOW.minusHours(1))));

        List<ThanksGroup> groups = service.unseenFor(otto, NOW);

        assertEquals(2, groups.size());
        assertSame(order, groups.get(0).getOrder());
        assertEquals(List.of("Paula", "Nik"), groups.get(0).getNames());
        assertEquals(NOW.minusHours(1), groups.get(0).getLatest());
        assertSame(older, groups.get(1).getOrder());
        assertEquals("Paula and Lea", groups.get(1).getNamesLabel());
    }

    @Test
    void theCardOnlyShowsThanksForTheUsersOwnWork() {
        FoodOrder nikPaid = order(31L, lea, FoodOrder.OrderStatus.CLOSED);
        nikPaid.setPaidByName("Nik");
        when(thanksRepo.findByCreatedAtAfterOrderByCreatedAtAscIdAsc(any())).thenReturn(List.of(
                thanks(order, paula, NOW.minusDays(1)),
                thanks(nikPaid, paula, NOW.minusDays(1)),
                // Thanks Nik said himself for Lea's order are for Lea, not for him
                thanks(nikPaid, nik, NOW.minusHours(2))));

        List<ThanksGroup> forNik = service.unseenFor(nik, NOW);
        assertEquals(1, forNik.size());
        assertSame(nikPaid, forNik.get(0).getOrder());
        assertEquals(List.of("Paula"), forNik.get(0).getNames());

        List<ThanksGroup> forLea = service.unseenFor(lea, NOW);
        assertEquals(1, forLea.size());
        assertEquals(List.of("Paula", "Nik"), forLea.get(0).getNames());

        assertTrue(service.unseenFor(paula, NOW).isEmpty());
    }

    @Test
    void theCallerFindsTheThanksOnTheCardAndInTheOverview() {
        order.setCaller(nik);
        when(thanksRepo.findByCreatedAtAfterOrderByCreatedAtAscIdAsc(any())).thenReturn(List.of(
                thanks(order, paula, NOW.minusDays(1)),
                // His own thanks to Otto aren't for him
                thanks(order, nik, NOW.minusHours(2))));
        when(thanksRepo.findAll()).thenReturn(List.of(
                thanks(order, paula, NOW.minusDays(1)),
                thanks(order, nik, NOW.minusHours(2))));

        List<ThanksGroup> forNik = service.unseenFor(nik, NOW);
        assertEquals(1, forNik.size());
        assertEquals(List.of("Paula"), forNik.get(0).getNames());
        assertEquals(1, service.countReceived(nik));

        // Otto, the creator, still gets both
        assertEquals(List.of("Paula", "Nik"), service.unseenFor(otto, NOW).get(0).getNames());
    }

    @Test
    void closingTheCardHidesTheThanksSaidUntilThen() {
        LocalDateTime seen = NOW.minusDays(1);
        otto.setThanksSeenAt(seen);
        service.unseenFor(otto, NOW);
        verify(thanksRepo).findByCreatedAtAfterOrderByCreatedAtAscIdAsc(seen);

        // Closed long ago: the card still only looks back CARD_DAYS days
        otto.setThanksSeenAt(NOW.minusDays(40));
        service.unseenFor(otto, NOW);
        verify(thanksRepo).findByCreatedAtAfterOrderByCreatedAtAscIdAsc(NOW.minusDays(ThanksService.CARD_DAYS));

        service.markSeen(otto, NOW);
        assertEquals(NOW, otto.getThanksSeenAt());
        verify(userRepo).save(otto);
    }

    @Test
    void manyNamesAreShortened() {
        ThanksGroup group = new ThanksGroup(order);
        for (String name : List.of("Anna", "Ben", "Carl", "Dora", "Emil")) group.add(name, NOW);
        assertEquals("Anna, Ben and 3 others", group.getNamesLabel());
    }

    @Test
    void theOverviewCountsAllThanksForTheUsersWork() {
        FoodOrder leaOrder = order(32L, lea, FoodOrder.OrderStatus.CLOSED);
        when(thanksRepo.findAll()).thenReturn(List.of(
                thanks(order, paula, NOW),
                thanks(order, nik, NOW),
                thanks(leaOrder, otto, NOW)));

        assertEquals(2, service.countReceived(otto));
        assertEquals(1, service.countReceived(lea));
        assertEquals(0, service.countReceived(paula));
    }
}
