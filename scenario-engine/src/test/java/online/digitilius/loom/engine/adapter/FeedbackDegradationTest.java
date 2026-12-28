/*
 * Copyright 2026 Stanislav Makarov
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package online.digitilius.loom.engine.adapter;

import online.digitilius.loom.engine.engine.HostEffect;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class FeedbackDegradationTest {

    @Test
    void telegramUsesNativeDelivery() {
        HostEffect.CallbackToast callback = new HostEffect.CallbackToast("ok");
        HostEffect.BubbleToast bubble = new HostEffect.BubbleToast("hi", Duration.ofSeconds(1));
        HostEffect.DismissInbound dismiss = new HostEffect.DismissInbound("m1");

        assertInstanceOf(
                FeedbackDegradation.FeedbackPlan.Native.class,
                FeedbackDegradation.plan(callback, ChannelCapabilities.TELEGRAM));
        assertInstanceOf(
                FeedbackDegradation.FeedbackPlan.Native.class,
                FeedbackDegradation.plan(bubble, ChannelCapabilities.TELEGRAM));
        assertInstanceOf(
                FeedbackDegradation.FeedbackPlan.Native.class,
                FeedbackDegradation.plan(dismiss, ChannelCapabilities.TELEGRAM));
    }

    @Test
    void maxDegradesCallbackAndDismiss() {
        HostEffect.CallbackToast callback = new HostEffect.CallbackToast("ok");
        HostEffect.BubbleToast bubble = new HostEffect.BubbleToast("hi", Duration.ofSeconds(1));
        HostEffect.DismissInbound dismiss = new HostEffect.DismissInbound("m1");

        assertInstanceOf(
                FeedbackDegradation.FeedbackPlan.InlineQuote.class,
                FeedbackDegradation.plan(callback, ChannelCapabilities.MAX));
        assertInstanceOf(
                FeedbackDegradation.FeedbackPlan.Native.class,
                FeedbackDegradation.plan(bubble, ChannelCapabilities.MAX));
        assertInstanceOf(
                FeedbackDegradation.FeedbackPlan.Drop.class,
                FeedbackDegradation.plan(dismiss, ChannelCapabilities.MAX));
    }

    @Test
    void cliUsesInlineOrDrop() {
        HostEffect.CallbackToast callback = new HostEffect.CallbackToast("ok");
        HostEffect.BubbleToast bubble = new HostEffect.BubbleToast("hi", Duration.ofSeconds(1));
        HostEffect.DismissInbound dismiss = new HostEffect.DismissInbound("m1");

        assertInstanceOf(
                FeedbackDegradation.FeedbackPlan.InlineQuote.class,
                FeedbackDegradation.plan(callback, ChannelCapabilities.CLI));
        assertInstanceOf(
                FeedbackDegradation.FeedbackPlan.InlineQuote.class,
                FeedbackDegradation.plan(bubble, ChannelCapabilities.CLI));
        assertInstanceOf(
                FeedbackDegradation.FeedbackPlan.Drop.class,
                FeedbackDegradation.plan(dismiss, ChannelCapabilities.CLI));
    }
}