#import <XCTest/XCTest.h>
@import OpenKuiklyIOSRender;
@import OpenKuiklyA2UIIOSRender;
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

@interface A2UIExtensionTestShadow : NSObject <KuiklyRenderShadowProtocol>
@property (nonatomic, strong) NSMutableDictionary<NSString *, id> *properties;
@end

@implementation A2UIExtensionTestShadow
- (instancetype)init {
    if (self = [super init]) {
        _properties = [NSMutableDictionary new];
    }
    return self;
}
- (void)hrv_setPropWithKey:(NSString *)key propValue:(id)value {
    self.properties[key] = value ?: NSNull.null;
}
- (CGSize)hrv_calculateRenderViewSizeWithConstraintSize:(CGSize)constraintSize {
    return CGSizeMake(constraintSize.width, 17);
}
- (NSString *)hrv_callWithMethod:(NSString *)method params:(NSString *)params {
    return method;
}
@end

@interface A2UIExtensionTestView : KRView
@property (nonatomic, copy) NSString *marker;
@property (nonatomic, strong) id<KuiklyRenderShadowProtocol> receivedShadow;
@property (nonatomic, assign) NSUInteger removalCount;
@property (nonatomic, assign) NSUInteger reuseCount;
@end

@implementation A2UIExtensionTestView
+ (id<KuiklyRenderShadowProtocol>)hrv_createShadow {
    return [A2UIExtensionTestShadow new];
}
- (void)hrv_setShadow:(id<KuiklyRenderShadowProtocol>)shadow {
    self.receivedShadow = shadow;
}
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
    self.marker = nil;
    self.receivedShadow = nil;
    [super hrv_prepareForeReuse];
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
- (instancetype)init {
    if (self = [super init]) {
        _marker = @"class-module";
    }
    return self;
}
- (NSString *)hrv_callWithMethod:(NSString *)method params:(NSString *)params callback:(KuiklyRenderCallback)callback {
    self.callCount += 1;
    if (callback) callback(self.marker);
    return self.marker;
}
@end

@interface A2UIExtensionExportedTestModule : TDFBaseModule
@property (nonatomic, weak) KuiklyRenderView *hr_rootView;
@property (nonatomic, strong) KuiklyContextParam *hr_contextParam;
@end

@implementation A2UIExtensionExportedTestModule
TDF_EXPORT_MODULE(A2UIOriginalExportedModule)
@end

@interface A2UIRenderExtensionTests : XCTestCase
@property (nonatomic, strong) NSMutableArray<NSString *> *customNames;
@end

@implementation A2UIRenderExtensionTests

- (void)setUp {
    [super setUp];
    [A2UIIOSRuntime install];
    self.customNames = [NSMutableArray new];
}

- (void)tearDown {
    for (NSString *name in self.customNames) {
        [A2UISurfaceView unregisterCustomRenderView:name];
    }
    [super tearDown];
}

- (KuiklyRenderLayerHandler *)handlerWithRoot:(UIView *)root contextParam:(KuiklyContextParam *)contextParam {
    return [[KuiklyRenderLayerHandler alloc] initWithRootView:root contextParam:contextParam];
}

- (KuiklyContextParam *)contextParam {
    return [KuiklyContextParam newWithPageName:@"original-channel-regression" resourceFolderUrl:nil];
}

- (void)testBuiltInAndExportedViewsUseTheOriginalClassChannel {
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root contextParam:[self contextParam]];
    [A2UIRenderHelper createRenderViewWithHandler:handler tag:@1 viewName:@"KRView"];
    XCTAssertEqual([(id)[handler viewWithTag:@1] class], KRView.class);
    NSString *name = NSStringFromClass(A2UIExtensionTestView.class);
    XCTAssertEqual(NSClassFromString(name), A2UIExtensionTestView.class);
    [handler createRenderViewWithTag:@2 viewName:name];
    A2UIExtensionTestView *view = (id)[handler viewWithTag:@2];
    XCTAssertEqual(view.class, A2UIExtensionTestView.class);
    XCTAssertEqual((UIView *)view.hr_rootView, root);
    [handler setPropWithTag:@2 propKey:@"marker" propValue:@"updated"];
    [handler setRenderViewFrameWithTag:@2 frame:CGRectMake(4, 8, 120, 40)];
    XCTAssertEqualObjects(view.marker, @"updated");
    XCTAssertTrue(CGRectEqualToRect(view.frame, CGRectMake(4, 8, 120, 40)));
    [handler insertSubRenderViewWithParentTag:@(-1) childTag:@2 atIndex:0];
    XCTAssertEqual(view.superview, root);
    [handler removeRenderViewWithTag:@2];
    XCTAssertNil(view.superview);
    XCTAssertNil([handler viewWithTag:@2]);
    XCTAssertEqual(view.removalCount, 1u);
    XCTAssertEqual(view.reuseCount, 1u);
    [handler removeRenderViewWithTag:@1];
}

- (void)testExportedClassShadowKeepsOriginalMeasurementPropertyAndApplyChannels {
    NSString *name = NSStringFromClass(A2UIExtensionTestView.class);
    XCTAssertTrue([A2UIRenderHelper viewSupportsShadow:name]);
    UIView *root = [UIView new];
    KuiklyContextParam *param = [self contextParam];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root contextParam:param];
    [A2UIRenderHelper createShadowWithHandler:handler tag:@1 viewName:name];
    A2UIExtensionTestShadow *shadow = [A2UIRenderHelper shadowWithHandler:handler tag:@1];
    XCTAssertEqual(shadow.class, A2UIExtensionTestShadow.class);
    XCTAssertEqual(shadow.properties[@"contextParam"], param);
    [A2UIRenderHelper applyShadowPropWithHandler:handler tag:@1 key:@"marker" value:@"shadow-property"];
    XCTAssertEqualObjects(shadow.properties[@"marker"], @"shadow-property");
    XCTAssertTrue(CGSizeEqualToSize([A2UIRenderHelper calculateSizeWithHandler:handler tag:@1 constraintSize:CGSizeMake(90, 100)], CGSizeMake(90, 17)));
    XCTAssertEqualObjects([A2UIRenderHelper callShadowMethodWithHandler:handler tag:@1 method:@"read" params:@"{}"], @"read");
    [handler createRenderViewWithTag:@1 viewName:name];
    [A2UIRenderHelper applyShadowWithHandler:handler tag:@1 shadow:shadow];
    A2UIExtensionTestView *view = (id)[handler viewWithTag:@1];
    XCTAssertEqual(view.receivedShadow, shadow);
    [handler removeRenderViewWithTag:@1];
    XCTAssertEqual([handler shadowWithTag:@1], shadow);
    [A2UIRenderHelper removeShadowWithHandler:handler tag:@1];
    [handler createShadowWithTag:@1 viewName:name];
    XCTAssertNotEqual([handler shadowWithTag:@1], shadow);
    [handler removeShadowWithTag:@1];
}

- (void)testRetaggingPreservesIndependentShadowLifetimesAndOriginalClassReuse {
    NSString *name = NSStringFromClass(A2UIExtensionTestView.class);
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root contextParam:[self contextParam]];
    [handler createShadowWithTag:@1 viewName:name];
    id originalShadow = [handler shadowWithTag:@1];
    [handler createRenderViewWithTag:@1 viewName:name];
    A2UIExtensionTestView *view = (id)[handler viewWithTag:@1];
    [handler createShadowWithTag:@2 viewName:name];
    id targetShadow = [handler shadowWithTag:@2];
    XCTAssertNotEqual(originalShadow, targetShadow);
    [handler updateViewTagWithCurTag:@1 newTag:@2];
    XCTAssertNil([handler viewWithTag:@1]);
    XCTAssertEqual([handler viewWithTag:@2], view);
    XCTAssertEqual([handler shadowWithTag:@1], originalShadow);
    XCTAssertEqual([handler shadowWithTag:@2], targetShadow);
    [handler removeShadowWithTag:@1];
    [handler removeRenderViewWithTag:@2];
    XCTAssertEqual([handler shadowWithTag:@2], targetShadow);
    XCTAssertEqual(view.removalCount, 1u);
    XCTAssertEqual(view.reuseCount, 1u);
    [handler removeShadowWithTag:@2];
    [handler createRenderViewWithTag:@3 viewName:name];
    XCTAssertEqual([handler viewWithTag:@3], view);
    XCTAssertEqual((UIView *)view.hr_rootView, root);
    [handler removeRenderViewWithTag:@3];
}

- (void)testClassViewsReuseOnlyWithinTheirOwnHandler {
    NSString *name = NSStringFromClass(A2UIExtensionTestView.class);
    UIView *firstRoot = [UIView new];
    UIView *secondRoot = [UIView new];
    KuiklyRenderLayerHandler *first = [self handlerWithRoot:firstRoot contextParam:[self contextParam]];
    KuiklyRenderLayerHandler *second = [self handlerWithRoot:secondRoot contextParam:[self contextParam]];
    [first createRenderViewWithTag:@1 viewName:name];
    A2UIExtensionTestView *view = (id)[first viewWithTag:@1];
    [first setPropWithTag:@1 propKey:@"marker" propValue:@"before-reuse"];
    [first removeRenderViewWithTag:@1];
    [first createRenderViewWithTag:@2 viewName:name];
    [second createRenderViewWithTag:@2 viewName:name];
    A2UIExtensionTestView *other = (id)[second viewWithTag:@2];
    XCTAssertEqual([first viewWithTag:@2], view);
    XCTAssertNotEqual(other, view);
    XCTAssertNil(view.marker);
    XCTAssertEqual(view.reuseCount, 1u);
    XCTAssertEqual(other.reuseCount, 0u);
    XCTAssertEqual((UIView *)view.hr_rootView, firstRoot);
    XCTAssertEqual((UIView *)other.hr_rootView, secondRoot);
    [first removeRenderViewWithTag:@2];
    XCTAssertEqual(view.removalCount, 2u);
    XCTAssertEqual(view.reuseCount, 2u);
    XCTAssertEqual([second viewWithTag:@2], other);
    [second removeRenderViewWithTag:@2];
}

- (void)testCatalogAliasUsesFixedAdapterWhileExportedBusinessClassStaysIndependent {
    NSString *name = @"A2UICatalog_host_CustomConstructor";
    XCTAssertNil(NSClassFromString(name));
    __block NSUInteger creatorCalls = 0;
    [self.customNames addObject:name];
    [A2UISurfaceView registerCustomRenderView:name creator:^{
        creatorCalls += 1;
        A2UIExtensionTestView *view = [A2UIExtensionTestView new];
        view.marker = @"custom-constructor";
        return view;
    }];
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root contextParam:[self contextParam]];
    [handler createRenderViewWithTag:@1 viewName:@"A2UICustomRenderView"];
    [handler setPropWithTag:@1 propKey:@"_a2uiViewName" propValue:name];
    UIView *adapter = (id)[handler viewWithTag:@1];
    A2UIExtensionTestView *content = (id)adapter.subviews.firstObject;
    XCTAssertEqual(adapter.class, NSClassFromString(@"A2UICustomRenderView"));
    XCTAssertEqual(content.class, A2UIExtensionTestView.class);
    XCTAssertEqualObjects(content.marker, @"custom-constructor");
    XCTAssertEqual((UIView *)content.hr_rootView, root);
    [handler createRenderViewWithTag:@2 viewName:NSStringFromClass(A2UIExtensionTestView.class)];
    A2UIExtensionTestView *exported = (id)[handler viewWithTag:@2];
    XCTAssertNotEqual(exported, content);
    XCTAssertNil(exported.marker);
    XCTAssertEqual(creatorCalls, 1u);
    [handler removeRenderViewWithTag:@1];
    XCTAssertNil(content.superview);
    [handler removeRenderViewWithTag:@2];
    XCTAssertNil(NSClassFromString(name));
}

- (void)testOriginalClassModuleInstancesAreCachedPerHandlerWithContextAndCallbacks {
    NSString *name = NSStringFromClass(A2UIExtensionTestModule.class);
    A2UIExtensionTestRootView *firstRoot = [A2UIExtensionTestRootView new];
    A2UIExtensionTestRootView *secondRoot = [A2UIExtensionTestRootView new];
    firstRoot.contextParam = [self contextParam];
    secondRoot.contextParam = [self contextParam];
    KuiklyRenderLayerHandler *first = [self handlerWithRoot:firstRoot contextParam:firstRoot.contextParam];
    KuiklyRenderLayerHandler *second = [self handlerWithRoot:secondRoot contextParam:secondRoot.contextParam];
    A2UIExtensionTestModule *firstModule = (id)[first moduleWithName:name];
    A2UIExtensionTestModule *secondModule = (id)[second moduleWithName:name];
    XCTAssertEqual(firstModule.class, A2UIExtensionTestModule.class);
    XCTAssertEqual(secondModule.class, A2UIExtensionTestModule.class);
    XCTAssertEqual([first moduleWithName:name], firstModule);
    XCTAssertNotEqual(firstModule, secondModule);
    XCTAssertEqual((UIView *)firstModule.hr_rootView, firstRoot);
    XCTAssertEqual(firstModule.hr_contextParam, firstRoot.contextParam);
    XCTAssertEqual(firstModule.delegate.rootView, firstRoot);
    XCTAssertEqual((UIView *)secondModule.hr_rootView, secondRoot);
    XCTAssertEqual(secondModule.hr_contextParam, secondRoot.contextParam);
    XCTAssertEqual(secondModule.delegate.rootView, secondRoot);
    firstModule.marker = @"first-only";
    __block id callbackResult = nil;
    XCTAssertEqualObjects([first callModuleMethodWithModuleName:name method:@"read" params:@"{}" callback:^(id result) { callbackResult = result; }], @"first-only");
    XCTAssertEqualObjects(callbackResult, @"first-only");
    XCTAssertEqual(firstModule.callCount, 1u);
    XCTAssertEqual(secondModule.callCount, 0u);
    XCTAssertEqualObjects(secondModule.marker, @"class-module");
    [A2UIIOSRuntime install];
    XCTAssertEqual([first moduleWithName:name], firstModule);
}

- (void)testOriginalTDFExportResolvesWithoutAnObjectiveCClassOfTheModuleName {
    NSString *tdfName = @"A2UIOriginalExportedModule";
    XCTAssertNil(NSClassFromString(tdfName));
    XCTAssertEqual(TDGGetModuleClass(tdfName), A2UIExtensionExportedTestModule.class);
    A2UIExtensionTestRootView *firstRoot = [A2UIExtensionTestRootView new];
    A2UIExtensionTestRootView *secondRoot = [A2UIExtensionTestRootView new];
    firstRoot.contextParam = [self contextParam];
    secondRoot.contextParam = [self contextParam];
    KuiklyRenderLayerHandler *first = [self handlerWithRoot:firstRoot contextParam:firstRoot.contextParam];
    KuiklyRenderLayerHandler *second = [self handlerWithRoot:secondRoot contextParam:secondRoot.contextParam];
    A2UIExtensionExportedTestModule *firstModule = (id)[first moduleWithName:tdfName];
    A2UIExtensionExportedTestModule *secondModule = (id)[second moduleWithName:tdfName];
    XCTAssertEqual(firstModule.class, A2UIExtensionExportedTestModule.class);
    XCTAssertEqual(secondModule.class, A2UIExtensionExportedTestModule.class);
    XCTAssertEqual([first moduleWithName:tdfName], firstModule);
    XCTAssertNotEqual(firstModule, secondModule);
    XCTAssertEqual(firstModule.hr_contextParam, firstRoot.contextParam);
    XCTAssertEqual(secondModule.hr_contextParam, secondRoot.contextParam);
    XCTAssertEqual(firstModule.delegate.rootView, firstRoot);
    XCTAssertEqual(secondModule.delegate.rootView, secondRoot);
}

@end
