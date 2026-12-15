package com.example.androidmessageapp.feature.device;

import com.example.androidmessageapp.feature.device.data.NotificationPolicy;
import org.junit.Test;
import static org.junit.Assert.*;
public class NotificationPolicyTest {
 @Test public void socketAndPushClaimTheSameMessageOnce() {
  NotificationPolicy policy = new NotificationPolicy(); assertTrue(policy.claim("a")); assertFalse(policy.claim("a"));
  NotificationPolicy restored = new NotificationPolicy(); restored.restore(policy.snapshot()); assertFalse(restored.claim("a"));
 }
 @Test public void boundedLedgerIsClearedOnAccountChange() {
  NotificationPolicy policy = new NotificationPolicy(); for(int i=0;i<600;i++) policy.claim("m"+i);
  assertEquals(512,policy.snapshot().size()); policy.clear(); assertTrue(policy.claim("m599"));
 }
}