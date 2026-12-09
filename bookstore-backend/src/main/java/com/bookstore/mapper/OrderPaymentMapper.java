package com.bookstore.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bookstore.entity.OrderPayment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OrderPaymentMapper extends BaseMapper<OrderPayment> {
    @Select("SELECT * FROM order_payments WHERE merchant_payment_no = #{merchantPaymentNo} FOR UPDATE")
    OrderPayment selectByMerchantPaymentNoForUpdate(@Param("merchantPaymentNo") String merchantPaymentNo);
}
