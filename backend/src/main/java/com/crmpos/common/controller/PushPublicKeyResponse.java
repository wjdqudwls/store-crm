package com.crmpos.common.controller;

/** 웹 푸시 VAPID 공개키. 서버에 키가 없으면 {@code publicKey}가 null이다. */
public record PushPublicKeyResponse(String publicKey) {
}
