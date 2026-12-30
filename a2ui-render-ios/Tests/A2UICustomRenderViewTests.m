#import <XCTest/XCTest.h>
@import OpenKuiklyA2UIIOSRender;
@import OpenKuiklyIOSRender;
#if __has_include(<OpenKuiklyA2UIIOSRender/OpenKuiklyA2UIIOSRender-Swift.h>)
#import <OpenKuiklyA2UIIOSRender/OpenKuiklyA2UIIOSRender-Swift.h>
#else
#import "OpenKuiklyA2UIIOSRender-Swift.h"
#endif

@interface A2UICreatorTestShadow : NSObject <KuiklyRenderShadowProtocol>
@end

@implementation A2UICreatorTestShadow
- (void)hrv_setPropWithKey:(NSString *)key propValue:(id)value {
}
- (CGSize)hrv_calculateRenderViewSizeWithConstraintSize:(CGSize)constraintSize {
    return constraintSize;
}
- (NSString *)hrv_callWithMethod:(NSString *)method params:(NSString *)params {
    return method;
}
@end

@interface A2UICreatorTestView : KRView
@property (nonatomic, copy) NSString *value;
@property (nonatomic, strong) NSMutableDictionary<NSString *, id> *properties;
@property (nonatomic, copy) KuiklyRenderCallback eventCallback;
@property (nonatomic, copy) NSString *calledMethod;
@property (nonatomic, copy) NSString *calledParams;
@property (nonatomic, weak) UIView *rootWhenCalled;
@property (nonatomic, strong) id<KuiklyRenderShadowProtocol> receivedShadow;
@property (nonatomic, weak) UIView *rootWhenShadowApplied;
@property (nonatomic, assign) NSUInteger shadowApplyCount;
@property (nonatomic, strong) NSMutableArray<NSNumber *> *insertionIndices;
@property (nonatomic, weak) UIView *rootWhenChildInserted;
@property (nonatomic, assign) NSUInteger removalCount;
@property (nonatomic, assign) NSUInteger reuseCount;
@end

@implementation A2UICreatorTestView
- (instancetype)init {
    if (self = [super init]) {
        _properties = [NSMutableDictionary new];
        _insertionIndices = [NSMutableArray new];
    }
    return self;
}
- (void)hrv_setShadow:(id<KuiklyRenderShadowProtocol>)shadow {
    self.receivedShadow = shadow;
    self.shadowApplyCount += 1;
    self.rootWhenShadowApplied = (UIView *)self.hr_rootView;
}
- (void)hrv_insertSubview:(UIView *)subView atIndex:(NSInteger)index {
    [self.insertionIndices addObject:@(index)];
    self.rootWhenChildInserted = (UIView *)self.hr_rootView;
    [super hrv_insertSubview:subView atIndex:index];
}
- (void)hrv_setPropWithKey:(NSString *)key propValue:(id)value {
    self.properties[key] = value ?: NSNull.null;
    if ([key isEqualToString:@"testValue"]) {
        self.value = value;
    } else if ([key isEqualToString:@"onCustomEvent"]) {
        self.eventCallback = value;
    } else {
        [super hrv_setPropWithKey:key propValue:value];
    }
}
- (void)hrv_callWithMethod:(NSString *)method params:(NSString *)params callback:(KuiklyRenderCallback)callback {
    self.calledMethod = method;
    self.calledParams = params;
    self.rootWhenCalled = (UIView *)self.hr_rootView;
    if (callback) callback(@{@"value": self.value ?: @""});
}
- (void)hrv_removeFromSuperview {
    self.removalCount += 1;
    [super hrv_removeFromSuperview];
}
- (void)hrv_prepareForeReuse {
    self.reuseCount += 1;
    self.eventCallback = nil;
    self.receivedShadow = nil;
    [self.insertionIndices removeAllObjects];
    [super hrv_prepareForeReuse];
}
@end

@interface A2UICustomRenderViewTests : XCTestCase
@property (nonatomic, strong) NSMutableArray<NSString *> *names;
@end

@implementation A2UICustomRenderViewTests

- (void)setUp {
    [super setUp];
    [A2UIIOSRuntime install];
    self.names = [NSMutableArray new];
}

- (void)tearDown {
    for (NSString *name in self.names) {
        [A2UISurfaceView unregisterCustomRenderView:name];
    }
    [super tearDown];
}

- (void)registerName:(NSString *)name value:(NSString *)value {
    [self.names addObject:name];
    [A2UISurfaceView registerCustomRenderView:name creator:^{
        A2UICreatorTestView *view = [A2UICreatorTestView new];
        view.value = value;
        return view;
    }];
}

- (KuiklyRenderLayerHandler *)handlerWithRoot:(UIView *)root {
    KuiklyContextParam *param = [KuiklyContextParam newWithPageName:@"custom-render-test" resourceFolderUrl:nil];
    return [[KuiklyRenderLayerHandler alloc] initWithRootView:root contextParam:param];
}

- (UIView *)createAdapterWithHandler:(KuiklyRenderLayerHandler *)handler tag:(NSNumber *)tag name:(NSString *)name {
    [A2UIRenderHelper createRenderViewWithHandler:handler tag:tag viewName:@"A2UICustomRenderView"];
    [A2UIRenderHelper applyPropWithHandler:handler tag:tag key:@"_a2uiViewName" value:name];
    UIView *adapter = (id)[handler viewWithTag:tag];
    XCTAssertEqual(adapter.class, NSClassFromString(@"A2UICustomRenderView"));
    XCTAssertEqual(adapter.subviews.count, 1u);
    return adapter;
}

- (void)testExportedClassUsesOriginalNativeAndDirectRendererConstructors {
    NSString *name = NSStringFromClass(A2UICreatorTestView.class);
    XCTAssertEqual(NSClassFromString(name), A2UICreatorTestView.class);
    A2UICreatorTestView *exported = (id)[A2UIRenderHelper createExportedViewForClassName:name];
    XCTAssertEqual(exported.class, A2UICreatorTestView.class);
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root];
    [A2UIRenderHelper createRenderViewWithHandler:handler tag:@1 viewName:name];
    [handler createRenderViewWithTag:@2 viewName:name];
    A2UICreatorTestView *first = (id)[handler viewWithTag:@1];
    A2UICreatorTestView *second = (id)[handler viewWithTag:@2];
    XCTAssertEqual(first.class, A2UICreatorTestView.class);
    XCTAssertEqual(second.class, A2UICreatorTestView.class);
    XCTAssertNotEqual(first, second);
    XCTAssertEqual((UIView *)first.hr_rootView, root);
    [A2UIRenderHelper applyPropWithHandler:handler tag:@1 key:@"testValue" value:@"updated"];
    [A2UIRenderHelper applyFrameWithHandler:handler tag:@1 frame:CGRectMake(4, 8, 100, 80)];
    XCTAssertEqualObjects(first.value, @"updated");
    XCTAssertTrue(CGRectEqualToRect(first.frame, CGRectMake(4, 8, 100, 80)));
    [A2UIRenderHelper insertSubViewWithHandler:handler parentTag:@(-1) childTag:@1 atIndex:0];
    [handler insertSubRenderViewWithParentTag:@1 childTag:@2 atIndex:0];
    XCTAssertEqual(first.superview, root);
    XCTAssertEqual(second.superview, first);
    [handler removeRenderViewWithTag:@2];
    [handler removeRenderViewWithTag:@1];
    XCTAssertNil(second.superview);
    XCTAssertNil(first.superview);
    XCTAssertEqual(first.removalCount, 1u);
    XCTAssertEqual(first.reuseCount, 1u);
}

- (void)testClassNameRegistrationDoesNotOverrideTheOriginalConstructorOrBuiltInViews {
    NSString *name = NSStringFromClass(A2UICreatorTestView.class);
    __block NSUInteger creatorCalls = 0;
    [self.names addObject:name];
    [A2UISurfaceView registerCustomRenderView:name creator:^{
        creatorCalls += 1;
        A2UICreatorTestView *view = [A2UICreatorTestView new];
        view.value = @"factory-configured";
        return view;
    }];
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root];
    [A2UIRenderHelper createRenderViewWithHandler:handler tag:@1 viewName:name];
    A2UICreatorTestView *view = (id)[handler viewWithTag:@1];
    XCTAssertEqual(view.class, A2UICreatorTestView.class);
    XCTAssertNil(view.value);
    [A2UIRenderHelper createRenderViewWithHandler:handler tag:@2 viewName:@"KRView"];
    XCTAssertEqual([(id)[handler viewWithTag:@2] class], KRView.class);
    XCTAssertEqual(creatorCalls, 0u);
    [handler removeRenderViewWithTag:@1];
    [handler removeRenderViewWithTag:@2];
    [A2UISurfaceView unregisterCustomRenderView:name];
    [handler createRenderViewWithTag:@3 viewName:name];
    XCTAssertEqual([(id)[handler viewWithTag:@3] class], A2UICreatorTestView.class);
    XCTAssertEqual(creatorCalls, 0u);
    [handler removeRenderViewWithTag:@3];
}

- (void)testAliasRegistrationIsLazyAndUsesOnlyTheFixedAdapterClass {
    NSString *name = @"A2UICatalog_test_lazy_View";
    __block NSUInteger creatorCalls = 0;
    [self.names addObject:name];
    [A2UISurfaceView registerCustomRenderView:name creator:^{
        creatorCalls += 1;
        return [A2UICreatorTestView new];
    }];
    XCTAssertNil(NSClassFromString(name));
    XCTAssertEqual(creatorCalls, 0u);
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root];
    [handler createRenderViewWithTag:@1 viewName:@"A2UICustomRenderView"];
    UIView *adapter = (id)[handler viewWithTag:@1];
    XCTAssertEqual(adapter.subviews.count, 0u);
    XCTAssertEqual(creatorCalls, 0u);
    [handler setPropWithTag:@1 propKey:@"_a2uiViewName" propValue:name];
    XCTAssertEqual(creatorCalls, 1u);
    XCTAssertEqual(adapter.subviews.firstObject.class, A2UICreatorTestView.class);
    XCTAssertNil(NSClassFromString(name));
    [handler removeRenderViewWithTag:@1];
    XCTAssertEqual(creatorCalls, 1u);
}

- (void)testAdapterReplaysPendingPropertiesAndForwardsEventsMethodsContextAndLayout {
    NSString *name = @"A2UICatalog_test_props_View";
    [self registerName:name value:@"created"];
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root];
    [handler createRenderViewWithTag:@1 viewName:@"A2UICustomRenderView"];
    [handler setPropWithTag:@1 propKey:@"testValue" propValue:@"pending-old"];
    [handler setPropWithTag:@1 propKey:@"testValue" propValue:@"pending-current"];
    __block id eventResult = nil;
    KuiklyRenderCallback event = ^(id result) { eventResult = result; };
    [handler setPropWithTag:@1 propKey:@"onCustomEvent" propValue:event];
    [handler setPropWithTag:@1 propKey:@"_a2uiViewName" propValue:name];
    UIView *adapter = (id)[handler viewWithTag:@1];
    A2UICreatorTestView *content = (id)adapter.subviews.firstObject;
    XCTAssertEqual(content.class, A2UICreatorTestView.class);
    XCTAssertEqualObjects(content.value, @"pending-current");
    XCTAssertNil(content.properties[@"_a2uiViewName"]);
    XCTAssertEqual((UIView *)content.hr_rootView, root);
    XCTAssertNotNil(content.eventCallback);
    if (content.eventCallback) content.eventCallback(@{@"source": @"business"});
    XCTAssertEqualObjects(eventResult, (@{@"source": @"business"}));
    [handler setPropWithTag:@1 propKey:@"testValue" propValue:@"updated"];
    [A2UIRenderHelper callViewMethodWithHandler:handler tag:@1 method:@"read" params:@"{\"key\":1}"];
    XCTAssertEqualObjects(content.calledMethod, @"read");
    XCTAssertEqualObjects(content.calledParams, @"{\"key\":1}");
    XCTAssertEqual(content.rootWhenCalled, root);
    __block id methodResult = nil;
    [handler callViewMethodWithTag:@1 method:@"read" params:nil callback:^(id result) { methodResult = result; }];
    XCTAssertNil(content.calledParams);
    XCTAssertEqualObjects(methodResult, (@{@"value": @"updated"}));
    [A2UIRenderHelper applyFrameWithHandler:handler tag:@1 frame:CGRectMake(4, 8, 120, 40)];
    [adapter setNeedsLayout];
    [adapter layoutIfNeeded];
    XCTAssertTrue(CGRectEqualToRect(adapter.frame, CGRectMake(4, 8, 120, 40)));
    XCTAssertTrue(CGRectEqualToRect(content.frame, adapter.bounds));
    [handler insertSubRenderViewWithParentTag:@(-1) childTag:@1 atIndex:0];
    XCTAssertEqual(adapter.superview, root);
    [A2UIRenderHelper removeRenderViewWithHandler:handler tag:@1];
    XCTAssertNil([handler viewWithTag:@1]);
    XCTAssertNil(adapter.superview);
    XCTAssertNil(content.superview);
    XCTAssertEqual(adapter.subviews.count, 0u);
    XCTAssertEqual(content.removalCount, 1u);
    XCTAssertEqual(content.reuseCount, 1u);
    XCTAssertNil(content.eventCallback);
}

- (void)testAdapterReplaysOnlyLatestPendingShadowAndForwardsLiveShadowUpdates {
    NSString *name = @"A2UICatalog_test_shadow_View";
    [self registerName:name value:@"shadow-content"];
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root];
    [handler createRenderViewWithTag:@1 viewName:@"A2UICustomRenderView"];
    UIView *adapter = (id)[handler viewWithTag:@1];
    A2UICreatorTestShadow *supersededShadow = [A2UICreatorTestShadow new];
    A2UICreatorTestShadow *pendingShadow = [A2UICreatorTestShadow new];
    [handler setShadowWithTag:@1 shadow:supersededShadow];
    [A2UIRenderHelper applyShadowWithHandler:handler tag:@1 shadow:pendingShadow];
    XCTAssertEqual(adapter.subviews.count, 0u);
    [handler setPropWithTag:@1 propKey:@"_a2uiViewName" propValue:name];
    A2UICreatorTestView *content = (id)adapter.subviews.firstObject;
    XCTAssertEqual(content.receivedShadow, pendingShadow);
    XCTAssertEqual(content.shadowApplyCount, 1u);
    XCTAssertEqual(content.rootWhenShadowApplied, root);
    A2UICreatorTestShadow *liveShadow = [A2UICreatorTestShadow new];
    [handler setShadowWithTag:@1 shadow:liveShadow];
    XCTAssertEqual(content.receivedShadow, liveShadow);
    XCTAssertEqual(content.shadowApplyCount, 2u);
    XCTAssertEqual(content.rootWhenShadowApplied, root);
    [handler removeRenderViewWithTag:@1];
    XCTAssertNil(content.receivedShadow);
    UIView *reused = [self createAdapterWithHandler:handler tag:@2 name:name];
    A2UICreatorTestView *replacement = (id)reused.subviews.firstObject;
    XCTAssertEqual(reused, adapter);
    XCTAssertNotEqual(replacement, content);
    XCTAssertNil(replacement.receivedShadow);
    XCTAssertEqual(replacement.shadowApplyCount, 0u);
    [handler removeRenderViewWithTag:@2];
}

- (void)testPendingShadowIsReleasedWhenAdapterIsRemovedBeforeContentCreation {
    NSString *name = @"A2UICatalog_test_pending_shadow_View";
    [self registerName:name value:@"fresh-content"];
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root];
    [handler createRenderViewWithTag:@1 viewName:@"A2UICustomRenderView"];
    UIView *adapter = (id)[handler viewWithTag:@1];
    __weak A2UICreatorTestShadow *weakShadow = nil;
    @autoreleasepool {
        A2UICreatorTestShadow *shadow = [A2UICreatorTestShadow new];
        weakShadow = shadow;
        [handler setShadowWithTag:@1 shadow:shadow];
        XCTAssertEqual(adapter.subviews.count, 0u);
    }
    XCTAssertNotNil(weakShadow);
    [handler removeRenderViewWithTag:@1];
    XCTAssertNil(weakShadow);
    UIView *reused = [self createAdapterWithHandler:handler tag:@2 name:name];
    A2UICreatorTestView *content = (id)reused.subviews.firstObject;
    XCTAssertEqual(reused, adapter);
    XCTAssertNil(content.receivedShadow);
    XCTAssertEqual(content.shadowApplyCount, 0u);
    [handler removeRenderViewWithTag:@2];
}

- (void)testAdapterForwardsOriginalChildInsertionLifecycleToBusinessContent {
    NSString *name = @"A2UICatalog_test_child_container_View";
    [self registerName:name value:@"container"];
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root];
    UIView *adapter = [self createAdapterWithHandler:handler tag:@1 name:name];
    A2UICreatorTestView *content = (id)adapter.subviews.firstObject;
    [handler insertSubRenderViewWithParentTag:@(-1) childTag:@1 atIndex:0];
    for (NSNumber *tag in @[@2, @3, @4]) {
        [handler createRenderViewWithTag:tag viewName:@"KRView"];
    }
    UIView *first = (id)[handler viewWithTag:@2];
    UIView *second = (id)[handler viewWithTag:@3];
    UIView *third = (id)[handler viewWithTag:@4];
    [handler insertSubRenderViewWithParentTag:@1 childTag:@2 atIndex:0];
    [A2UIRenderHelper insertSubViewWithHandler:handler parentTag:@1 childTag:@3 atIndex:0];
    [handler insertSubRenderViewWithParentTag:@1 childTag:@4 atIndex:1];
    XCTAssertEqualObjects(content.insertionIndices, (@[@0, @0, @1]));
    XCTAssertEqual(content.rootWhenChildInserted, root);
    XCTAssertEqual(first.superview, content);
    XCTAssertEqual(second.superview, content);
    XCTAssertEqual(third.superview, content);
    XCTAssertEqualObjects(content.subviews, (@[second, third, first]));
    XCTAssertEqualObjects(adapter.subviews, (@[content]));
    for (NSNumber *tag in @[@4, @3, @2]) {
        [handler removeRenderViewWithTag:tag];
    }
    XCTAssertEqual(content.subviews.count, 0u);
    XCTAssertNil(first.superview);
    XCTAssertNil(second.superview);
    XCTAssertNil(third.superview);
    [handler removeRenderViewWithTag:@1];
    XCTAssertNil(adapter.superview);
    XCTAssertNil(content.superview);
}

- (void)testReusedAdapterDoesNotLeakCatalogContentPropertiesOrCallbacks {
    NSString *firstName = @"A2UICatalog_test_a_Shared";
    NSString *secondName = @"A2UICatalog_test_b_Shared";
    [self registerName:firstName value:@"a"];
    [self registerName:secondName value:@"b"];
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root];
    UIView *adapter = [self createAdapterWithHandler:handler tag:@1 name:firstName];
    A2UICreatorTestView *firstContent = (id)adapter.subviews.firstObject;
    [handler setPropWithTag:@1 propKey:@"catalogOnly" propValue:@"first"];
    [handler setPropWithTag:@1 propKey:@"backgroundColor" propValue:@"#123456"];
    __block NSUInteger eventCalls = 0;
    [handler setPropWithTag:@1 propKey:@"onCustomEvent" propValue:^(id result) { eventCalls += 1; }];
    [handler removeRenderViewWithTag:@1];
    UIView *reused = [self createAdapterWithHandler:handler tag:@2 name:secondName];
    A2UICreatorTestView *secondContent = (id)reused.subviews.firstObject;
    XCTAssertEqual(reused, adapter);
    XCTAssertNotEqual(firstContent, secondContent);
    XCTAssertEqualObjects(secondContent.value, @"b");
    XCTAssertNil(secondContent.properties[@"catalogOnly"]);
    XCTAssertNil(secondContent.properties[@"backgroundColor"]);
    XCTAssertNil(secondContent.eventCallback);
    XCTAssertEqual(eventCalls, 0u);
    XCTAssertNil(firstContent.superview);
    XCTAssertEqual((UIView *)secondContent.hr_rootView, root);
    [handler removeRenderViewWithTag:@2];
}

- (void)testCatalogNamesAndHandlersKeepLiveInstancesIsolated {
    NSString *firstName = @"A2UICatalog_test_isolation_a_Shared";
    NSString *secondName = @"A2UICatalog_test_isolation_b_Shared";
    [self registerName:firstName value:@"a"];
    [self registerName:secondName value:@"b"];
    UIView *firstRoot = [UIView new];
    UIView *secondRoot = [UIView new];
    KuiklyRenderLayerHandler *first = [self handlerWithRoot:firstRoot];
    KuiklyRenderLayerHandler *second = [self handlerWithRoot:secondRoot];
    UIView *firstAdapter = [self createAdapterWithHandler:first tag:@1 name:firstName];
    UIView *catalogAdapter = [self createAdapterWithHandler:first tag:@2 name:secondName];
    UIView *secondAdapter = [self createAdapterWithHandler:second tag:@1 name:firstName];
    A2UICreatorTestView *firstContent = (id)firstAdapter.subviews.firstObject;
    A2UICreatorTestView *catalogContent = (id)catalogAdapter.subviews.firstObject;
    A2UICreatorTestView *secondContent = (id)secondAdapter.subviews.firstObject;
    XCTAssertNotEqual(firstAdapter, secondAdapter);
    XCTAssertNotEqual(firstContent, secondContent);
    XCTAssertEqualObjects(firstContent.value, @"a");
    XCTAssertEqualObjects(catalogContent.value, @"b");
    XCTAssertEqualObjects(secondContent.value, @"a");
    XCTAssertEqual((UIView *)firstContent.hr_rootView, firstRoot);
    XCTAssertEqual((UIView *)secondContent.hr_rootView, secondRoot);
    [first setPropWithTag:@1 propKey:@"testValue" propValue:@"only-first"];
    XCTAssertEqualObjects(secondContent.value, @"a");
    [first removeRenderViewWithTag:@1];
    XCTAssertEqual(secondAdapter.subviews.firstObject, secondContent);
    [first removeRenderViewWithTag:@2];
    [second removeRenderViewWithTag:@1];
}

- (void)testUnregisterDoesNotMutateLiveContentOrExportAClassForTheAlias {
    NSString *name = @"A2UICatalog_test_unregister_View";
    [self registerName:name value:@"live"];
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root];
    UIView *adapter = [self createAdapterWithHandler:handler tag:@1 name:name];
    A2UICreatorTestView *content = (id)adapter.subviews.firstObject;
    [A2UISurfaceView unregisterCustomRenderView:name];
    XCTAssertNil([A2UIRenderHelper createCustomViewForName:name]);
    XCTAssertNil(NSClassFromString(name));
    [handler setPropWithTag:@1 propKey:@"testValue" propValue:@"still-live"];
    XCTAssertEqualObjects(content.value, @"still-live");
    XCTAssertEqual(adapter.subviews.firstObject, content);
    [handler removeRenderViewWithTag:@1];
    XCTAssertNil(content.superview);
}

- (void)testAdapterRemovalClearsKuiklyWrapperAndReleasesBusinessContent {
    NSString *name = @"A2UICatalog_test_destroy_View";
    [self registerName:name value:@"destroy"];
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root];
    __weak UIView *weakContent = nil;
    @autoreleasepool {
        UIView *adapter = [self createAdapterWithHandler:handler tag:@1 name:name];
        weakContent = adapter.subviews.firstObject;
        [handler setPropWithTag:@1 propKey:@"wrapperBoxShadowView" propValue:@YES];
        [handler insertSubRenderViewWithParentTag:@(-1) childTag:@1 atIndex:0];
        XCTAssertEqual(root.subviews.count, 1u);
        XCTAssertNotNil(adapter.superview);
        [handler removeRenderViewWithTag:@1];
        XCTAssertNil([handler viewWithTag:@1]);
        XCTAssertEqual(root.subviews.count, 0u);
        XCTAssertEqual(adapter.subviews.count, 0u);
    }
    XCTAssertNil(weakContent);
}

@end
