package com.nameapp.service;

import com.nameapp.model.AppUser;
import com.nameapp.model.FoodOrder;
import com.nameapp.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Who phoned the order through: remembered when it's marked as ordered, kept on reopening. */
class OrderServiceCallerTest {

    private FoodOrderRepository orderRepo;
    private OrderService service;

    private AppUser otto;
    private AppUser nik;
    private AppUser paula;
    private FoodOrder order;

    @BeforeEach
    void setUp() {
        orderRepo = mock(FoodOrderRepository.class);
        service = new OrderService(orderRepo, mock(ItemListRepository.class), mock(ItemRepository.class),
                mock(UserOrderSelectionRepository.class), mock(SelectionItemRepository.class),
                mock(PaymentEventRepository.class));

        otto = user(1L, "Otto");
        nik = user(2L, "Nik");
        paula = user(3L, "Paula");

        order = new FoodOrder();
        order.setId(20L);
        order.setCreator(otto);
        order.setOrderDate(LocalDate.of(2026, 12, 14));
        when(orderRepo.findById(20L)).thenReturn(Optional.of(order));
    }

    private static AppUser user(Long id, String name) {
        AppUser user = new AppUser(name);
        user.setId(id);
        return user;
    }

    @Test
    void whoeverMarksItAsOrderedIsTheCaller() {
        service.markAsOrdered(20L, " Nik (ext. 42) ", nik);

        assertEquals(FoodOrder.OrderStatus.ORDERED, order.getStatus());
        assertSame(nik, order.getCaller());
        assertEquals("Nik (ext. 42)", order.getOrderedByContact());
        verify(orderRepo).save(order);
    }

    @Test
    void reopeningKeepsTheCallerUntilSomeoneCallsAgain() {
        service.markAsOrdered(20L, "Nik", nik);
        service.closeOrder(20L);

        service.reopenOrder(20L);
        assertEquals(FoodOrder.OrderStatus.OPEN, order.getStatus());
        assertNull(order.getOrderedByContact());
        assertSame(nik, order.getCaller());

        // Closed again without a new call: still Nik's call
        service.closeOrder(20L);
        assertSame(nik, order.getCaller());

        // Phoned through once more: whoever called last
        service.reopenOrder(20L);
        service.markAsOrdered(20L, "Paula", paula);
        assertSame(paula, order.getCaller());
    }
}
