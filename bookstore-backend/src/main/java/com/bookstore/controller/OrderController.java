package com.bookstore.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bookstore.dto.OrderRequest;
import com.bookstore.dto.OrderVO;
import com.bookstore.dto.ReviewRequest;
import com.bookstore.exception.ErrorCode;
import com.bookstore.service.OrderPaymentService;
import com.bookstore.service.OrderService;
import com.bookstore.util.Result;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;
    private final OrderPaymentService orderPaymentService;

    public OrderController(OrderService orderService, OrderPaymentService orderPaymentService) {
        this.orderService = orderService;
        this.orderPaymentService = orderPaymentService;
    }

    @PostMapping
    public Result<Long> place(Authentication auth, @Valid @RequestBody OrderRequest req) {
        Long userId = Long.valueOf(auth.getName());
        Long orderId = orderService.place(userId, req.getAddress());
        return Result.ok(orderId);
    }

    @GetMapping
    public Result<Page<OrderVO>> myOrders(Authentication auth,
                                           @RequestParam(defaultValue = "1") Integer page,
                                           @RequestParam(defaultValue = "10") Integer size) {
        size = Math.min(size, 100);
        Long userId = Long.valueOf(auth.getName());
        return Result.ok(orderService.pageByUser(userId, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Result<OrderVO>> detail(Authentication auth, @PathVariable Long id) {
        OrderVO order = orderService.detailForUser(id, Long.valueOf(auth.getName()));
        if (order == null){
            return ResponseEntity.status(404).body(
                    Result.<OrderVO>error(ErrorCode.ORDER_NOT_FOUND.getCode(),
                            ErrorCode.ORDER_NOT_FOUND.getMessage()));
        }
        return ResponseEntity.ok(Result.ok(order));
    }

    @PutMapping("/{id}/complete")
    public Result<Void> complete(Authentication auth, @PathVariable Long id) {
        Long userId = Long.valueOf(auth.getName());
        orderService.completeOrder(id, userId);
        return Result.ok();
    }

    @PostMapping("/{id}/review")
    public Result<Void> review(Authentication auth, @PathVariable Long id,
                                @Valid @RequestBody ReviewRequest req) {
        Long userId = Long.valueOf(auth.getName());
        orderService.review(id, userId, req);
        return Result.ok();
    }

    @PostMapping("/{id}/payment")
    public Result<String> pay(Authentication auth, @PathVariable Long id) {
        Long userId = Long.valueOf(auth.getName());
        String checkoutUrl = orderPaymentService.startPayment(id, userId);
        return Result.ok(checkoutUrl);
    }
}
