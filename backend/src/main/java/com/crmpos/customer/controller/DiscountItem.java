package com.crmpos.customer.controller;

import com.crmpos.common.type.GradeCode;

/** 등급별 할인율 (안내용, BR-10). */
public record DiscountItem(GradeCode grade, Integer rate) {
}
