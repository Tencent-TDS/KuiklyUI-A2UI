#import <XCTest/XCTest.h>
@import OpenKuiklyA2UIIOSRender;
@import OpenKuiklyIOSRender;
#if __has_include(<OpenKuiklyA2UIIOSRender/OpenKuiklyA2UIIOSRender-Swift.h>)
#import <OpenKuiklyA2UIIOSRender/OpenKuiklyA2UIIOSRender-Swift.h>
#else
#import "OpenKuiklyA2UIIOSRender-Swift.h"
#endif

@interface A2UICreatorTestView : KRView
@property (nonatomic, copy) NSString *value;
@end

@implementation A2UICreatorTestView
- (void)hrv_setPropWithKey:(NSString *)key propValue:(id)value {
    if ([key isEqualToString:@"testValue"]) {
        self.value = value;
    } else {
        [super hrv_setPropWithKey:key propValue:value];
    }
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

- (void)testCatalogFactoryWorksThroughNativeAndDirectRendererPaths {
    NSString *name = @"A2UICatalog_637573746f6d5f636f6d706f6e656e74735f636174616c6f675f76315f302e6a736f6e_4d794132554956696577";
    [self registerName:name value:@"created"];
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root];
    [A2UIRenderHelper createRenderViewWithHandler:handler tag:@1 viewName:name];
    [handler createRenderViewWithTag:@2 viewName:name];
    A2UICreatorTestView *first = (id)[handler viewWithTag:@1];
    A2UICreatorTestView *second = (id)[handler viewWithTag:@2];
    XCTAssertTrue([first isKindOfClass:A2UICreatorTestView.class]);
    XCTAssertEqualObjects(first.value, @"created");
    XCTAssertEqualObjects(second.value, @"created");
    XCTAssertNotEqual(first, second);
    XCTAssertEqual((UIView *)first.hr_rootView, root);
    [handler setPropWithTag:@1 propKey:@"testValue" propValue:@"updated"];
    [handler setRenderViewFrameWithTag:@1 frame:CGRectMake(0, 0, 100, 80)];
    XCTAssertEqualObjects(first.value, @"updated");
    XCTAssertTrue(CGRectEqualToRect(first.frame, CGRectMake(0, 0, 100, 80)));
    [handler insertSubRenderViewWithParentTag:@(-1) childTag:@1 atIndex:0];
    [handler insertSubRenderViewWithParentTag:@1 childTag:@2 atIndex:0];
    XCTAssertEqual(first.superview, root);
    XCTAssertEqual(second.superview, first);
    [handler removeRenderViewWithTag:@2];
    [handler removeRenderViewWithTag:@1];
    XCTAssertNil(second.superview);
    XCTAssertNil(first.superview);
}

- (void)testCatalogsSharingOneNativeClassKeepTheirCreatorsIsolated {
    [self registerName:@"A2UICatalog_test_a_Shared" value:@"a"];
    [self registerName:@"A2UICatalog_test_b_Shared" value:@"b"];
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root];
    [handler createRenderViewWithTag:@1 viewName:self.names[0]];
    [handler createRenderViewWithTag:@2 viewName:self.names[1]];
    XCTAssertEqualObjects(((A2UICreatorTestView *)[handler viewWithTag:@1]).value, @"a");
    XCTAssertEqualObjects(((A2UICreatorTestView *)[handler viewWithTag:@2]).value, @"b");
    [handler removeRenderViewWithTag:@1];
    [handler createRenderViewWithTag:@3 viewName:self.names[1]];
    XCTAssertEqualObjects(((A2UICreatorTestView *)[handler viewWithTag:@3]).value, @"b");
}

- (void)testRegistrationAfterHandlerCreationAndReplacementUseCurrentCreator {
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root];
    NSString *name = @"A2UICatalog_test_lifecycle_View";
    [self registerName:name value:@"old"];
    [handler createRenderViewWithTag:@1 viewName:name];
    UIView *oldView = (id)[handler viewWithTag:@1];
    [handler removeRenderViewWithTag:@1];
    [A2UISurfaceView unregisterCustomRenderView:name];
    XCTAssertNil([KuiklyRenderExtensionRegistry viewFactoryForName:name]);
    XCTAssertNil(NSClassFromString(name));
    [self registerName:name value:@"new"];
    [handler createRenderViewWithTag:@2 viewName:name];
    XCTAssertEqualObjects(((A2UICreatorTestView *)[handler viewWithTag:@2]).value, @"new");
    XCTAssertNotEqual((UIView *)[handler viewWithTag:@2], oldView);
    UIView *otherRoot = [UIView new];
    KuiklyRenderLayerHandler *other = [self handlerWithRoot:otherRoot];
    [handler createRenderViewWithTag:@3 viewName:name];
    [other createRenderViewWithTag:@3 viewName:name];
    XCTAssertNotEqual([handler viewWithTag:@3], [other viewWithTag:@3]);
}

- (void)testDemoBusinessViewCreatesAndReceivesPropertiesUnderCatalogName {
    Class businessClass = NSClassFromString(@"MyA2UIView");
    XCTAssertNotNil(businessClass);
    NSString *name = @"A2UICatalog_test_demo_MyA2UIView";
    [self.names addObject:name];
    [A2UISurfaceView registerCustomRenderView:name creator:^{
        return [[businessClass alloc] init];
    }];
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root];
    for (NSNumber *tag in @[@1, @2]) {
        [A2UIRenderHelper createRenderViewWithHandler:handler tag:tag viewName:name];
        UIView *view = (id)[handler viewWithTag:tag];
        XCTAssertTrue([view isKindOfClass:businessClass]);
        [handler setPropWithTag:tag propKey:@"text" propValue:@"catalog business view"];
        [handler setRenderViewFrameWithTag:tag frame:CGRectMake(0, 0, 200, 200)];
        XCTAssertTrue([view.subviews filteredArrayUsingPredicate:[NSPredicate predicateWithBlock:^BOOL(UIView *child, NSDictionary *bindings) {
            return [child isKindOfClass:UILabel.class] && [((UILabel *)child).text isEqualToString:@"catalog business view"];
        }]].count > 0);
        [handler insertSubRenderViewWithParentTag:@(-1) childTag:tag atIndex:0];
        [handler removeRenderViewWithTag:tag];
        XCTAssertNil(view.superview);
    }
}

- (void)testExistingClassHasPriorityOverRegisteredCreatorWithoutChangingBuiltInViews {
    NSString *name = NSStringFromClass(A2UICreatorTestView.class);
    __block NSUInteger creatorCalls = 0;
    [self.names addObject:name];
    [A2UISurfaceView registerCustomRenderView:name creator:^{
        creatorCalls += 1;
        A2UICreatorTestView *view = [A2UICreatorTestView new];
        view.value = @"factory-configured";
        return view;
    }];
    XCTAssertNotNil([KuiklyRenderExtensionRegistry viewFactoryForName:name]);
    UIView *root = [UIView new];
    KuiklyRenderLayerHandler *handler = [self handlerWithRoot:root];
    [A2UIRenderHelper createRenderViewWithHandler:handler tag:@1 viewName:name];
    A2UICreatorTestView *view = (id)[handler viewWithTag:@1];
    XCTAssertEqual(view.class, A2UICreatorTestView.class);
    XCTAssertNil(view.value);
    XCTAssertEqual(creatorCalls, 0u);
    [A2UIRenderHelper createRenderViewWithHandler:handler tag:@2 viewName:@"KRView"];
    XCTAssertEqual([(id)[handler viewWithTag:@2] class], KRView.class);
    XCTAssertEqual(creatorCalls, 0u);
}

@end
