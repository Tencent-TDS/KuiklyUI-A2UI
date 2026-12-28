#import <XCTest/XCTest.h>
@import OpenKuiklyIOSRender;
@import OpenKuiklyA2UIIOSRender;
#import <OpenKuiklyIOSRender/KuiklyRenderExtensionRegistry.h>
#if __has_include(<OpenKuiklyA2UIIOSRender/OpenKuiklyA2UIIOSRender-Swift.h>)
#import <OpenKuiklyA2UIIOSRender/OpenKuiklyA2UIIOSRender-Swift.h>
#else
#import "OpenKuiklyA2UIIOSRender-Swift.h"
#endif

@interface A2UIExtensionTestRootView : UIView
@property (nonatomic, strong) KuiklyContextParam *contextParam;
@end

@implementation A2UIExtensionTestRootView
@end

@interface A2UIExtensionTestView : KRView
@property (nonatomic, copy) NSString *marker;
@property (nonatomic, assign) NSUInteger removalCount;
@property (nonatomic, assign) NSUInteger reuseCount;
@end

@implementation A2UIExtensionTestView
- (void)hrv_setPropWithKey:(NSString *)key propValue:(id)value {
    if ([key isEqualToString:@"marker"]) {
        self.marker = value;
    } else {
        [super hrv_setPropWithKey:key propValue:value];
    }
}
- (void)hrv_removeFromSuperview {
    self.removalCount += 1;
    [super hrv_removeFromSuperview];
}
- (void)hrv_prepareForeReuse {
    self.reuseCount += 1;
    [super hrv_prepareForeReuse];
}
@end

@interface A2UIExtensionTestShadow : NSObject <KuiklyRenderShadowProtocol>
@property (nonatomic, strong) NSMutableDictionary<NSString *, id> *properties;
@end

@implementation A2UIExtensionTestShadow
- (instancetype)init {
    self = [super init];
    if (self) {
        _properties = [NSMutableDictionary new];
    }
    return self;
}
- (void)hrv_setPropWithKey:(NSString *)key propValue:(id)value {
    self.properties[key] = value;
}
- (CGSize)hrv_calculateRenderViewSizeWithConstraintSize:(CGSize)constraintSize {
    return CGSizeMake(constraintSize.width, 17);
}
- (NSString *)hrv_callWithMethod:(NSString *)method params:(NSString *)params {
    return method;
}
@end

@interface A2UIExtensionTestModule : NSObject <TDFModuleProtocol, KuiklyRenderModuleExportProtocol>
@property (nonatomic, weak) KuiklyRenderView *hr_rootView;
@property (nonatomic, strong) KuiklyContextParam *hr_contextParam;
@property (nonatomic, strong) id<TDFBridgeDelegate> delegate;
@property (nonatomic, copy) NSString *marker;
@property (nonatomic, assign) NSUInteger callCount;
@end

@implementation A2UIExtensionTestModule
- (id)hrv_callWithMethod:(NSString *)method params:(id)params callback:(KuiklyRenderCallback)callback {
    self.callCount += 1;
    if (callback) {
        callback(self.marker);
    }
    return self.marker;
}
@end

@interface A2UIExtensionExportedTestModule : TDFBaseModule
@end

@implementation A2UIExtensionExportedTestModule
TDF_EXPORT_MODULE(A2UIRegistryExportedModule)
@end

@interface A2UIObjCMockProvider : NSObject <KuiklyRenderExtension>
@property (nonatomic, copy) NSString *extensionId;
@property (nonatomic, copy) NSDictionary<NSString *, KuiklyRenderViewFactory *> *viewFactories;
@property (nonatomic, copy) NSDictionary<NSString *, KuiklyRenderModuleCreator> *moduleFactories;
@property (nonatomic, strong) NSMutableArray<NSString *> *viewLookups;
@property (nonatomic, strong) NSMutableArray<NSString *> *moduleLookups;
@property (nonatomic, copy) void (^contextCallback)(id, KuiklyContextParam *, NSString *);
@end

@implementation A2UIObjCMockProvider
- (instancetype)init {
    self = [super init];
    if (self) {
        _viewFactories = @{};
        _moduleFactories = @{};
        _viewLookups = [NSMutableArray new];
        _moduleLookups = [NSMutableArray new];
    }
    return self;
}
- (KuiklyRenderViewFactory *)viewFactoryForName:(NSString *)name {
    [self.viewLookups addObject:name];
    return self.viewFactories[name];
}
- (KuiklyRenderModuleCreator)moduleFactoryForName:(NSString *)name {
    [self.moduleLookups addObject:name];
    return self.moduleFactories[name];
}
- (void)prepareContextWithCode:(id)code contextParam:(KuiklyContextParam *)contextParam instanceId:(NSString *)instanceId {
    if (self.contextCallback) {
        self.contextCallback(code, contextParam, instanceId);
    }
}
@end

@interface A2UIRenderExtensionTests : XCTestCase
@property (nonatomic, strong) NSMutableArray<A2UIObjCMockProvider *> *providers;
@end

@implementation A2UIRenderExtensionTests

- (void)setUp {
    [super setUp];
    [A2UIIOSRuntime install];
    self.providers = [NSMutableArray new];
}

- (void)tearDown {
    for (A2UIObjCMockProvider *provider in self.providers.reverseObjectEnumerator) {
        [KuiklyRenderExtensionRegistry unregisterExtension:provider];
        provider.contextCallback = nil;
    }
    self.providers = nil;
    [super tearDown];
}

- (A2UIObjCMockProvider *)providerWithId:(NSString *)extensionId {
    A2UIObjCMockProvider *provider = [A2UIObjCMockProvider new];
    provider.extensionId = extensionId;
    [self.providers addObject:provider];
    return provider;
}

- (KuiklyRenderViewFactory *)factoryWithMarker:(NSString *)marker {
    return [[KuiklyRenderViewFactory alloc] initWithViewCreator:^{
        A2UIExtensionTestView *view = [A2UIExtensionTestView new];
        view.marker = marker;
        return view;
    } shadowCreator:nil];
}

- (KuiklyRenderLayerHandler *)handlerWithRoot:(UIView *)root contextParam:(KuiklyContextParam *)contextParam {
    return [[KuiklyRenderLayerHandler alloc] initWithRootView:root contextParam:contextParam];
}

- (KuiklyContextParam *)contextParam {
    return [KuiklyContextParam newWithPageName:@"extension-regression" resourceFolderUrl:nil];
}

- (void)testBlankExtensionIdsAreRejectedWithoutInvokingProviders {
    NSString *name = @"A2UIRegistryBlankIdView";
    for (NSString *extensionId in @[@"", @" \t\n"]) {
        A2UIObjCMockProvider *provider = [self providerWithId:extensionId];
        provider.viewFactories = @{name: [self factoryWithMarker:@"invalid"]};
        XCTAssertThrowsSpecificNamed([KuiklyRenderExtensionRegistry registerExtension:provider],
                                     NSException, NSInvalidArgumentException);
        XCTAssertNil([KuiklyRenderExtensionRegistry viewFactoryForName:name]);
        XCTAssertEqual(provider.viewLookups.count, 0u);
    }
}

- (void)testDuplicateIdsAndIdentityUnregisterPreserveTheRegisteredProvider {
    NSString *name = @"A2UIRegistryDuplicateIdView";
    A2UIObjCMockProvider *first = [self providerWithId:@"test.registry.duplicate"];
    A2UIObjCMockProvider *duplicate = [self providerWithId:first.extensionId];
    KuiklyRenderViewFactory *firstFactory = [self factoryWithMarker:@"first"];
    first.viewFactories = @{name: firstFactory};
    duplicate.viewFactories = @{name: [self factoryWithMarker:@"duplicate"]};
    [KuiklyRenderExtensionRegistry registerExtension:first];
    XCTAssertNoThrow([KuiklyRenderExtensionRegistry registerExtension:first]);
    XCTAssertThrowsSpecificNamed([KuiklyRenderExtensionRegistry registerExtension:duplicate],
                                 NSException, NSInvalidArgumentException);
    XCTAssertEqual([KuiklyRenderExtensionRegistry viewFactoryForName:name], firstFactory);
    XCTAssertEqual(first.viewLookups.count, 1u);
    XCTAssertEqual(duplicate.viewLookups.count, 0u);
    [KuiklyRenderExtensionRegistry unregisterExtension:duplicate];
    XCTAssertEqual([KuiklyRenderExtensionRegistry viewFactoryForName:name], firstFactory);
    [KuiklyRenderExtensionRegistry unregisterExtension:first];
    XCTAssertNil([KuiklyRenderExtensionRegistry viewFactoryForName:name]);
    [KuiklyRenderExtensionRegistry registerExtension:duplicate];
    XCTAssertEqual([KuiklyRenderExtensionRegistry viewFactoryForName:name], duplicate.viewFactories[name]);
}

- (void)testViewAndModuleResolutionUseRegistrationOrderAndFallbackAfterUnregister {
    NSString *viewName = @"A2UIRegistryOrderedView";
    NSString *moduleName = @"A2UIRegistryOrderedModule";
    A2UIObjCMockProvider *first = [self providerWithId:@"test.registry.order.first"];
    A2UIObjCMockProvider *second = [self providerWithId:@"test.registry.order.second"];
    first.viewFactories = @{viewName: [self factoryWithMarker:@"first"]};
    second.viewFactories = @{viewName: [self factoryWithMarker:@"second"]};
    KuiklyRenderModuleCreator firstCreator = ^{ return [A2UIExtensionTestModule new]; };
    KuiklyRenderModuleCreator secondCreator = ^{ return [A2UIExtensionTestModule new]; };
    first.moduleFactories = @{moduleName: firstCreator};
    second.moduleFactories = @{moduleName: secondCreator};
    [KuiklyRenderExtensionRegistry registerExtension:first];
    [KuiklyRenderExtensionRegistry registerExtension:second];
    XCTAssertEqual([KuiklyRenderExtensionRegistry viewFactoryForName:viewName], first.viewFactories[viewName]);
    XCTAssertEqual([KuiklyRenderExtensionRegistry moduleFactoryForName:moduleName], first.moduleFactories[moduleName]);
    XCTAssertEqual(second.viewLookups.count, 0u);
    XCTAssertEqual(second.moduleLookups.count, 0u);
    [KuiklyRenderExtensionRegistry unregisterExtension:first];
    XCTAssertEqual([KuiklyRenderExtensionRegistry viewFactoryForName:viewName], second.viewFactories[viewName]);
    XCTAssertEqual([KuiklyRenderExtensionRegistry moduleFactoryForName:moduleName], second.moduleFactories[moduleName]);
    [KuiklyRenderExtensionRegistry unregisterExtension:second];
    XCTAssertNil([KuiklyRenderExtensionRegistry viewFactoryForName:viewName]);
    XCTAssertNil([KuiklyRenderExtensionRegistry moduleFactoryForName:moduleName]);
}

- (void)testRegistrationAndLookupDoNotEagerlyCreateViewsShadowsOrModules {
    __block NSUInteger viewCount = 0;
    __block NSUInteger shadowCount = 0;
    __block NSUInteger moduleCount = 0;
    NSString *viewName = @"A2UIRegistryLazyView";
    NSString *moduleName = @"A2UIRegistryLazyModule";
    A2UIObjCMockProvider *provider = [self providerWithId:@"test.registry.lazy"];
    KuiklyRenderViewFactory *factory = [[KuiklyRenderViewFactory alloc] initWithViewCreator:^{
        viewCount += 1;
        return [A2UIExtensionTestView new];
    } shadowCreator:^{
        shadowCount += 1;
        return [A2UIExtensionTestShadow new];
    }];
    KuiklyRenderModuleCreator creator = ^{
        moduleCount += 1;
        return [A2UIExtensionTestModule new];
    };
    provider.viewFactories = @{viewName: factory};
    provider.moduleFactories = @{moduleName: creator};
    [KuiklyRenderExtensionRegistry registerExtension:provider];
    XCTAssertEqual(provider.viewLookups.count, 0u);
    XCTAssertEqual(provider.moduleLookups.count, 0u);
    XCTAssertEqual([KuiklyRenderExtensionRegistry viewFactoryForName:viewName], factory);
    XCTAssertNotNil([KuiklyRenderExtensionRegistry moduleFactoryForName:moduleName]);
    XCTAssertEqual(viewCount, 0u);
    XCTAssertEqual(shadowCount, 0u);
    XCTAssertEqual(moduleCount, 0u);
    A2UIExtensionTestRootView *root = [A2UIExtensionTestRootView new];
    root.contextParam = [self contextParam];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root contextParam:root.contextParam];
    [handler createRenderViewWithTag:@1 viewName:viewName];
    [handler createShadowWithTag:@1 viewName:viewName];
    A2UIExtensionTestModule *module = (id)[handler moduleWithName:moduleName];
    XCTAssertNotNil(module);
    XCTAssertEqual(module.hr_contextParam, root.contextParam);
    XCTAssertEqual(viewCount, 1u);
    XCTAssertEqual(shadowCount, 1u);
    XCTAssertEqual(moduleCount, 1u);
}

- (void)testBuiltInViewResolutionDoesNotConsultGlobalFactories {
    A2UIObjCMockProvider *provider = [self providerWithId:@"test.registry.builtin"];
    __block NSUInteger creations = 0;
    provider.viewFactories = @{@"KRView": [[KuiklyRenderViewFactory alloc] initWithViewCreator:^{
        creations += 1;
        return [A2UIExtensionTestView new];
    } shadowCreator:nil]};
    [KuiklyRenderExtensionRegistry registerExtension:provider];
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root contextParam:[self contextParam]];
    [handler createRenderViewWithTag:@1 viewName:@"KRView"];
    XCTAssertEqual([(id)[handler viewWithTag:@1] class], KRView.class);
    XCTAssertEqual(provider.viewLookups.count, 0u);
    XCTAssertEqual(creations, 0u);
}

- (void)testUnknownViewFactoryReceivesRootPropertiesFrameAndLifecycleWithoutStaleReuse {
    NSString *name = @"A2UIRegistryLifecycleView";
    XCTAssertNil(NSClassFromString(name));
    A2UIObjCMockProvider *oldProvider = [self providerWithId:@"test.registry.lifecycle"];
    oldProvider.viewFactories = @{name: [self factoryWithMarker:@"old"]};
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root contextParam:[self contextParam]];
    [KuiklyRenderExtensionRegistry registerExtension:oldProvider];
    [handler createRenderViewWithTag:@1 viewName:name];
    A2UIExtensionTestView *oldView = (id)[handler viewWithTag:@1];
    XCTAssertEqualObjects(oldView.marker, @"old");
    XCTAssertEqual((UIView *)oldView.hr_rootView, root);
    [handler setPropWithTag:@1 propKey:@"marker" propValue:@"updated"];
    [handler setRenderViewFrameWithTag:@1 frame:CGRectMake(4, 8, 120, 40)];
    XCTAssertEqualObjects(oldView.marker, @"updated");
    XCTAssertTrue(CGRectEqualToRect(oldView.frame, CGRectMake(4, 8, 120, 40)));
    [handler insertSubRenderViewWithParentTag:@(-1) childTag:@1 atIndex:0];
    XCTAssertEqual(oldView.superview, root);
    [handler removeRenderViewWithTag:@1];
    XCTAssertNil(oldView.superview);
    XCTAssertEqual(oldView.removalCount, 1u);
    XCTAssertEqual(oldView.reuseCount, 0u);
    [KuiklyRenderExtensionRegistry unregisterExtension:oldProvider];
    A2UIObjCMockProvider *newProvider = [self providerWithId:oldProvider.extensionId];
    newProvider.viewFactories = @{name: [self factoryWithMarker:@"new"]};
    [KuiklyRenderExtensionRegistry registerExtension:newProvider];
    [handler createRenderViewWithTag:@2 viewName:name];
    A2UIExtensionTestView *newView = (id)[handler viewWithTag:@2];
    XCTAssertNotEqual(oldView, newView);
    XCTAssertEqualObjects(newView.marker, @"new");
    XCTAssertEqual((UIView *)newView.hr_rootView, root);
    [handler removeRenderViewWithTag:@2];
}

- (void)testShadowIsCreatedOnlyByTheCurrentlySelectedViewFactory {
    NSString *name = @"A2UIRegistrySelectedShadowView";
    __block NSUInteger fallbackShadowCount = 0;
    A2UIObjCMockProvider *first = [self providerWithId:@"test.registry.shadow.first"];
    A2UIObjCMockProvider *second = [self providerWithId:@"test.registry.shadow.second"];
    first.viewFactories = @{name: [self factoryWithMarker:@"without-shadow"]};
    second.viewFactories = @{name: [[KuiklyRenderViewFactory alloc] initWithViewCreator:^{
        return [A2UIExtensionTestView new];
    } shadowCreator:^{
        fallbackShadowCount += 1;
        return [A2UIExtensionTestShadow new];
    }]};
    [KuiklyRenderExtensionRegistry registerExtension:first];
    [KuiklyRenderExtensionRegistry registerExtension:second];
    KuiklyContextParam *param = [self contextParam];
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root contextParam:param];
    [handler createShadowWithTag:@1 viewName:name];
    XCTAssertEqual(fallbackShadowCount, 0u);
    XCTAssertEqual(second.viewLookups.count, 0u);
    XCTAssertNoThrow([handler removeShadowWithTag:@1]);
    [KuiklyRenderExtensionRegistry unregisterExtension:first];
    [handler createShadowWithTag:@2 viewName:name];
    A2UIExtensionTestShadow *shadow = (id)[handler shadowWithTag:@2];
    XCTAssertTrue([shadow isKindOfClass:A2UIExtensionTestShadow.class]);
    XCTAssertEqual(shadow.properties[@"contextParam"], param);
    XCTAssertEqual(fallbackShadowCount, 1u);
    XCTAssertTrue(CGSizeEqualToSize([handler calculateRenderViewSizeWithTag:@2 constraintSize:CGSizeMake(90, 100)], CGSizeMake(90, 17)));
    [handler removeShadowWithTag:@2];
}

- (void)testModuleFactoriesCreatePerHandlerInstancesAndCacheWithinTheHandler {
    NSString *name = @"A2UIRegistryPerHandlerModule";
    __block NSUInteger creations = 0;
    A2UIObjCMockProvider *provider = [self providerWithId:@"test.registry.modules"];
    KuiklyRenderModuleCreator creator = ^{
        creations += 1;
        A2UIExtensionTestModule *module = [A2UIExtensionTestModule new];
        module.marker = @"factory-module";
        return module;
    };
    provider.moduleFactories = @{name: creator};
    [KuiklyRenderExtensionRegistry registerExtension:provider];
    A2UIExtensionTestRootView *firstRoot = [A2UIExtensionTestRootView new];
    A2UIExtensionTestRootView *secondRoot = [A2UIExtensionTestRootView new];
    firstRoot.contextParam = [self contextParam];
    secondRoot.contextParam = [self contextParam];
    KuiklyRenderLayerHandler *first = [self handlerWithRoot:firstRoot contextParam:firstRoot.contextParam];
    KuiklyRenderLayerHandler *second = [self handlerWithRoot:secondRoot contextParam:secondRoot.contextParam];
    A2UIExtensionTestModule *firstModule = (id)[first moduleWithName:name];
    A2UIExtensionTestModule *secondModule = (id)[second moduleWithName:name];
    XCTAssertEqual([first moduleWithName:name], firstModule);
    XCTAssertNotEqual(firstModule, secondModule);
    XCTAssertEqual(creations, 2u);
    XCTAssertEqual((UIView *)firstModule.hr_rootView, firstRoot);
    XCTAssertEqual(firstModule.hr_contextParam, firstRoot.contextParam);
    XCTAssertEqual(firstModule.delegate.rootView, firstRoot);
    XCTAssertEqual((UIView *)secondModule.hr_rootView, secondRoot);
    XCTAssertEqual(secondModule.hr_contextParam, secondRoot.contextParam);
    XCTAssertEqualObjects([first callModuleMethodWithModuleName:name method:@"read" params:nil callback:nil], @"factory-module");
    XCTAssertEqual(firstModule.callCount, 1u);
    [KuiklyRenderExtensionRegistry unregisterExtension:provider];
    XCTAssertEqual([first moduleWithName:name], firstModule);
    XCTAssertEqual(creations, 2u);
}

- (void)testExistingClassAndTDFExportedModulesHavePriorityOverGlobalFactories {
    NSString *className = NSStringFromClass(A2UIExtensionTestModule.class);
    NSString *tdfName = @"A2UIRegistryExportedModule";
    XCTAssertNil(NSClassFromString(tdfName));
    XCTAssertEqual(TDGGetModuleClass(tdfName), A2UIExtensionExportedTestModule.class);
    __block NSUInteger creations = 0;
    A2UIObjCMockProvider *provider = [self providerWithId:@"test.registry.module-priority"];
    KuiklyRenderModuleCreator creator = ^{
        creations += 1;
        return [A2UIExtensionTestModule new];
    };
    provider.moduleFactories = @{className: creator, tdfName: creator};
    [KuiklyRenderExtensionRegistry registerExtension:provider];
    A2UIExtensionTestRootView *root = [A2UIExtensionTestRootView new];
    root.contextParam = [self contextParam];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root contextParam:root.contextParam];
    A2UIExtensionTestModule *module = (id)[handler moduleWithName:className];
    XCTAssertEqual(module.class, A2UIExtensionTestModule.class);
    XCTAssertEqual(module.hr_contextParam, root.contextParam);
    XCTAssertEqual([(id)[handler moduleWithName:tdfName] class], A2UIExtensionExportedTestModule.class);
    XCTAssertEqual(provider.moduleLookups.count, 0u);
    XCTAssertEqual(creations, 0u);
}

- (void)testRetaggingPreservesIndependentShadowLifetimesAndAllowsReplacementAfterRemoval {
    NSString *name = @"A2UIRegistryRetagShadowView";
    A2UIObjCMockProvider *provider = [self providerWithId:@"test.registry.retag"];
    KuiklyRenderViewFactory *factory = [[KuiklyRenderViewFactory alloc] initWithViewCreator:^{
        return [A2UIExtensionTestView new];
    } shadowCreator:^{
        return [A2UIExtensionTestShadow new];
    }];
    provider.viewFactories = @{name: factory};
    [KuiklyRenderExtensionRegistry registerExtension:provider];
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root contextParam:[self contextParam]];
    [handler createShadowWithTag:@1 viewName:name];
    id originalShadow = [handler shadowWithTag:@1];
    XCTAssertNotNil(originalShadow);
    [handler createRenderViewWithTag:@1 viewName:name];
    UIView *view = (id)[handler viewWithTag:@1];
    [handler createShadowWithTag:@2 viewName:name];
    id shadow = [handler shadowWithTag:@2];
    XCTAssertNotNil(shadow);
    XCTAssertNotEqual(originalShadow, shadow);
    [handler updateViewTagWithCurTag:@1 newTag:@2];
    XCTAssertNil([handler viewWithTag:@1]);
    XCTAssertEqual((UIView *)[handler viewWithTag:@2], view);
    XCTAssertEqual([handler shadowWithTag:@1], originalShadow);
    XCTAssertEqual([handler shadowWithTag:@2], shadow);
    [handler removeShadowWithTag:@1];
    XCTAssertEqual([handler shadowWithTag:@2], shadow);
    [handler removeRenderViewWithTag:@2];
    XCTAssertNil([handler viewWithTag:@2]);
    XCTAssertEqual([handler shadowWithTag:@2], shadow);
    [handler removeShadowWithTag:@2];
    provider.viewFactories = @{name: [self factoryWithMarker:@"replacement"]};
    [handler createRenderViewWithTag:@2 viewName:name];
    XCTAssertEqualObjects(((A2UIExtensionTestView *)[handler viewWithTag:@2]).marker, @"replacement");
    [handler removeRenderViewWithTag:@2];
}

- (void)testRetaggingPreservesTheTargetShadowAndKeepsGlobalViewsOutOfTheLocalReusePool {
    NSString *name = @"A2UIRegistryRetagGlobalView";
    XCTAssertNil(NSClassFromString(name));
    A2UIObjCMockProvider *provider = [self providerWithId:@"test.registry.retag-global"];
    provider.viewFactories = @{name: [[KuiklyRenderViewFactory alloc] initWithViewCreator:^{
        A2UIExtensionTestView *view = [A2UIExtensionTestView new];
        view.marker = @"global";
        return view;
    } shadowCreator:^{
        return [A2UIExtensionTestShadow new];
    }]};
    [KuiklyRenderExtensionRegistry registerExtension:provider];
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root contextParam:[self contextParam]];
    [handler createRenderViewWithTag:@1 viewName:name];
    A2UIExtensionTestView *globalView = (id)[handler viewWithTag:@1];
    XCTAssertEqualObjects(globalView.marker, @"global");
    [handler createShadowWithTag:@2 viewName:name];
    id shadow = [handler shadowWithTag:@2];
    XCTAssertNotNil(shadow);
    XCTAssertNoThrow([handler updateViewTagWithCurTag:@1 newTag:@2]);
    XCTAssertNil([handler viewWithTag:@1]);
    XCTAssertEqual((UIView *)[handler viewWithTag:@2], globalView);
    XCTAssertEqual([handler shadowWithTag:@2], shadow);
    [handler removeRenderViewWithTag:@2];
    XCTAssertNil([handler viewWithTag:@2]);
    XCTAssertEqual(globalView.removalCount, 1u);
    XCTAssertEqual(globalView.reuseCount, 0u);
    XCTAssertEqual([handler shadowWithTag:@2], shadow);
    [handler removeShadowWithTag:@2];
    NSUInteger globalLookups = provider.viewLookups.count;
    [handler createRenderViewWithTag:@3 viewName:NSStringFromClass(A2UIExtensionTestView.class)];
    A2UIExtensionTestView *localView = (id)[handler viewWithTag:@3];
    XCTAssertEqual(localView.class, A2UIExtensionTestView.class);
    XCTAssertNotEqual(localView, globalView);
    XCTAssertNil(localView.marker);
    XCTAssertNotEqualObjects(localView.marker, globalView.marker);
    XCTAssertEqual(localView.reuseCount, 0u);
    XCTAssertEqual(provider.viewLookups.count, globalLookups);
    [handler removeRenderViewWithTag:@3];
    XCTAssertEqual(globalView.reuseCount, 0u);
}

- (void)testExistingClassViewsStillUseTheLocalReusePool {
    NSString *name = NSStringFromClass(A2UIExtensionTestView.class);
    A2UIObjCMockProvider *provider = [self providerWithId:@"test.registry.local-reuse"];
    provider.viewFactories = @{name: [self factoryWithMarker:@"global"]};
    [KuiklyRenderExtensionRegistry registerExtension:provider];
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root contextParam:[self contextParam]];
    [handler createRenderViewWithTag:@1 viewName:name];
    A2UIExtensionTestView *localView = (id)[handler viewWithTag:@1];
    XCTAssertEqual(localView.class, A2UIExtensionTestView.class);
    XCTAssertNil(localView.marker);
    [handler removeRenderViewWithTag:@1];
    XCTAssertEqual(localView.removalCount, 1u);
    XCTAssertEqual(localView.reuseCount, 1u);
    [handler createRenderViewWithTag:@2 viewName:name];
    XCTAssertEqual((UIView *)[handler viewWithTag:@2], localView);
    XCTAssertEqual(localView.reuseCount, 1u);
    XCTAssertEqual((UIView *)localView.hr_rootView, root);
    XCTAssertEqual(provider.viewLookups.count, 0u);
    [handler removeRenderViewWithTag:@2];
    XCTAssertEqual(localView.removalCount, 2u);
    XCTAssertEqual(localView.reuseCount, 2u);
}

- (void)testPrepareContextForwardsCurrentValuesInOrderAndStopsAfterUnregister {
    A2UIObjCMockProvider *first = [self providerWithId:@"test.registry.context.first"];
    A2UIObjCMockProvider *second = [self providerWithId:@"test.registry.context.second"];
    NSDictionary *code = @{@"source": @"current-context-code"};
    KuiklyContextParam *param = [self contextParam];
    NSString *instanceId = @"registry-context-instance";
    NSMutableArray<NSString *> *callbacks = [NSMutableArray new];
    first.contextCallback = ^(id receivedCode, KuiklyContextParam *receivedParam, NSString *receivedId) {
        XCTAssertEqual(receivedCode, code);
        XCTAssertEqual(receivedParam, param);
        XCTAssertEqualObjects(receivedId, instanceId);
        [callbacks addObject:@"first"];
    };
    second.contextCallback = ^(id receivedCode, KuiklyContextParam *receivedParam, NSString *receivedId) {
        XCTAssertEqual(receivedCode, code);
        XCTAssertEqual(receivedParam, param);
        XCTAssertEqualObjects(receivedId, instanceId);
        [callbacks addObject:@"second"];
    };
    [KuiklyRenderExtensionRegistry registerExtension:first];
    [KuiklyRenderExtensionRegistry registerExtension:second];
    [KuiklyRenderExtensionRegistry prepareContextWithCode:code contextParam:param instanceId:instanceId];
    XCTAssertEqualObjects(callbacks, (@[@"first", @"second"]));
    [callbacks removeAllObjects];
    [KuiklyRenderExtensionRegistry unregisterExtension:first];
    [KuiklyRenderExtensionRegistry prepareContextWithCode:code contextParam:param instanceId:instanceId];
    XCTAssertEqualObjects(callbacks, (@[@"second"]));
}

@end
