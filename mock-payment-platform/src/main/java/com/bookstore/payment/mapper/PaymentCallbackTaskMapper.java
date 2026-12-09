package com.bookstore.payment.mapper;

import org.apache.ibatis.annotations.Mapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bookstore.payment.entity.PaymentCallbackTask;

@Mapper
public interface PaymentCallbackTaskMapper extends BaseMapper<PaymentCallbackTask> {
}
