import { createHmac } from 'node:crypto';
import type { Config } from '../../foundation/config.js';
import { AppError } from '../../foundation/errors.js';
export function iceConfiguration(config: Config, userId: string, sessionId: string, now: number) {
  if (!config.turnSecret || !config.turnUrls?.length) throw new AppError(503,'SERVICE_UNAVAILABLE','TURN chưa cấu hình');
  const expires = Math.floor(now/1000)+(config.turnTtlSeconds??300);
  const username=`${expires}:${userId}:${sessionId}`;
  const credential=createHmac('sha1',config.turnSecret).update(username).digest('base64');
  return {iceServers:[{urls:config.turnUrls,username,credential}],expiresAt:new Date(expires*1000).toISOString()};
}
