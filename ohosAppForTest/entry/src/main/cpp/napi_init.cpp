/*
 * Tencent is pleased to support the open source community by making KuiklyUI-A2UI
 * available.
 * Copyright (C) 2025 Tencent. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

/**
 * A2UI ohosApp entry C++ layer.
 *
 * This is a minimal napi_init.cpp that:
 * 1. Loads the Kotlin/Native libshared.so (containing A2UI's initKuikly function)
 * 2. Calls initKuikly() to register the "a2ui" page route and callKotlin callback
 * 3. Exports the initKuikly NAPI function for ArkTS to call
 *
 * Unlike the full Kuikly DSL ohosApp, A2UI doesn't need custom adapters
 * (color, font, image) since it uses standard Kuikly rendering.
 *
 * Custom A2UI components (e.g. `A2UIWeb`, `MyA2UIView`) are registered
 * **ArkTS-side only** via `registerA2UICustomRenderView(...)`. On OHOS
 * the KMP side therefore cannot drive measurement through the usual
 * `IKRRenderShadowExport` C++ registry (which only accepts creators
 * linked into the host app's own `libxxx_entry.so`). Intrinsic size is
 * instead reported through the ArkTS `measurer` registered alongside
 * the creator — A2UI picks it up via the standard Kuikly Module channel
 * (`A2UIBridgeModule.calculateCustomViewSize`, `syncCall=1`); JSON-side
 * `width` / `height` still act as a hard override. Android and iOS use
 * the same Module channel against platform-specific measurer tables.
 * See `docs/A2UI_CUSTOM_COMPONENT_GUIDE.md` for the authoring contract.
 */

#include "napi/native_api.h"
#include "thirdparty/biz_entry/libshared_api.h"
#include <string>

// ============================================================
// NAPI entry point
// ============================================================

static napi_value InitKuikly(napi_env env, napi_callback_info info) {
    // Kotlin/Native cinterop notes:
    //   `:a2ui` (the runtime-only shared lib) declares
    //   `@CName("initKuikly") fun initKuikly()` in A2UIKuiklyEntry.kt,
    //   which yields a top-level `extern initKuikly()` in libshared_api.h.
    //   The same name inside `api->kotlin.root` therefore gets renamed to
    //   `initKuikly_` by cinterop to avoid the collision. We deliberately
    //   call the top-level symbol — that's the intended C entry point.
    (void)libshared_symbols(); // keeps the symbol table loaded
    int handler = initKuikly();
    napi_value result;
    napi_create_int32(env, handler, &result);
    return result;
}

static bool GetStringArg(napi_env env, napi_value value, std::string& output) {
    size_t size = 0;
    if (napi_get_value_string_utf8(env, value, nullptr, 0, &size) != napi_ok) return false;
    output.resize(size + 1);
    if (napi_get_value_string_utf8(env, value, &output[0], size + 1, &size) != napi_ok) return false;
    output.resize(size);
    return true;
}

static napi_value A2UIRegisterCatalogView(napi_env env, napi_callback_info info) {
    size_t argc = 1;
    napi_value argv[1];
    napi_get_cb_info(env, info, &argc, argv, nullptr, nullptr);
    std::string binding;
    if (argc >= 1 && GetStringArg(env, argv[0], binding)) a2uiRegisterCatalogView(binding.c_str());
    return nullptr;
}

static napi_value A2UIUnregisterCatalogView(napi_env env, napi_callback_info info) {
    size_t argc = 1;
    napi_value argv[1];
    napi_get_cb_info(env, info, &argc, argv, nullptr, nullptr);
    std::string binding;
    if (argc >= 1 && GetStringArg(env, argv[0], binding)) a2uiUnregisterCatalogView(binding.c_str());
    return nullptr;
}

static napi_value A2UIRegisterCustomFunction(napi_env env, napi_callback_info info) {
    size_t argc = 2;
    napi_value argv[2];
    napi_get_cb_info(env, info, &argc, argv, nullptr, nullptr);
    std::string name, spec;
    if (argc >= 2 && GetStringArg(env, argv[0], name) && GetStringArg(env, argv[1], spec)) {
        a2uiRegisterCustomFunction(name.c_str(), spec.c_str());
    }
    return nullptr;
}

static napi_value A2UIUnregisterCustomFunction(napi_env env, napi_callback_info info) {
    size_t argc = 1;
    napi_value argv[1];
    napi_get_cb_info(env, info, &argc, argv, nullptr, nullptr);
    std::string name;
    if (argc >= 1 && GetStringArg(env, argv[0], name)) a2uiUnregisterCustomFunction(name.c_str());
    return nullptr;
}

EXTERN_C_START
static napi_value Init(napi_env env, napi_value exports) {
    napi_property_descriptor desc[] = {
        {"initKuikly", nullptr, InitKuikly, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"a2uiRegisterCatalogView", nullptr, A2UIRegisterCatalogView, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"a2uiUnregisterCatalogView", nullptr, A2UIUnregisterCatalogView, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"a2uiRegisterCustomFunction", nullptr, A2UIRegisterCustomFunction, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"a2uiUnregisterCustomFunction", nullptr, A2UIUnregisterCustomFunction, nullptr, nullptr, nullptr, napi_default, nullptr},
    };
    napi_define_properties(env, exports, sizeof(desc) / sizeof(desc[0]), desc);
    return exports;
}
EXTERN_C_END

static napi_module entry_module = {
    .nm_version = 1,
    .nm_flags = 0,
    .nm_filename = nullptr,
    .nm_register_func = Init,
    .nm_modname = "kuikly_entry",
    .nm_priv = static_cast<void *>(0),
    .reserved = {0},
};

extern "C" __attribute__((constructor)) void RegisterKuikly_EntryModule(void) {
    napi_module_register(&entry_module);
}
