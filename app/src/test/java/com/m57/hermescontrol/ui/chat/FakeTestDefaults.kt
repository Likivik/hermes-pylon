package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.ui.chat.fakes.FakeChatGateway
import com.m57.hermescontrol.ui.chat.fakes.FakeChatTransport
import io.mockk.mockk

/** Test-side defaults: the shared fixtures stay mock-free so preview builds compile without mockk. */
fun FakeChatTransport.forTests(): FakeChatTransport = apply { binding = mockk(relaxed = true) }

fun FakeChatGateway.forTests(): FakeChatGateway = apply { hermesApi = mockk(relaxed = true) }
