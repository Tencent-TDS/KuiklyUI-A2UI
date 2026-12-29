#import "A2UICustomRenderView.h"
#import "A2UIRenderHelper.h"

@interface A2UICustomRenderView ()
@property (nonatomic, strong) UIView<KuiklyRenderViewExportProtocol> *contentView;
@property (nonatomic, strong) NSMutableDictionary<NSString *, id> *pendingProps;
@property (nonatomic, strong) id<KuiklyRenderShadowProtocol> pendingShadow;
@end

@implementation A2UICustomRenderView

- (instancetype)init {
    if (self = [super init]) {
        _pendingProps = [NSMutableDictionary new];
    }
    return self;
}

- (void)hrv_setPropWithKey:(NSString *)key propValue:(id)value {
    if ([key isEqualToString:@"_a2uiViewName"]) {
        NSAssert(!_contentView, @"A2UI adapter cannot replace a live custom View");
        if (_contentView) return;
        UIView *view = [A2UIRenderHelper createCustomViewForName:value];
        NSAssert([view conformsToProtocol:@protocol(KuiklyRenderViewExportProtocol)], @"A2UI custom View must implement KuiklyRenderViewExportProtocol");
        if (![view conformsToProtocol:@protocol(KuiklyRenderViewExportProtocol)]) return;
        _contentView = (UIView<KuiklyRenderViewExportProtocol> *)view;
        [self addSubview:view];
        [self updateContentContext];
        if (_pendingShadow && [_contentView respondsToSelector:@selector(hrv_setShadow:)]) {
            [_contentView hrv_setShadow:_pendingShadow];
        }
        for (NSString *prop in _pendingProps) {
            [_contentView hrv_setPropWithKey:prop propValue:_pendingProps[prop]];
        }
        [_pendingProps removeAllObjects];
        [self setNeedsLayout];
        return;
    }
    [super hrv_setPropWithKey:key propValue:value];
    if (_contentView) {
        [self updateContentContext];
        [_contentView hrv_setPropWithKey:key propValue:value];
    } else {
        _pendingProps[key] = value ?: [NSNull null];
    }
}

- (void)setHr_rootView:(KuiklyRenderView *)rootView {
    [super setHr_rootView:rootView];
    [self updateContentContext];
}

- (void)updateContentContext {
    if ([_contentView respondsToSelector:@selector(setHr_rootView:)]) {
        _contentView.hr_rootView = self.hr_rootView;
    }
}

- (void)layoutSubviews {
    [super layoutSubviews];
    [self updateContentContext];
    _contentView.frame = self.bounds;
}

- (void)hrv_callWithMethod:(NSString *)method params:(NSString *)params callback:(KuiklyRenderCallback)callback {
    [self updateContentContext];
    if ([_contentView respondsToSelector:@selector(hrv_callWithMethod:params:callback:)]) {
        [_contentView hrv_callWithMethod:method params:params callback:callback];
    }
}

- (void)hrv_setShadow:(id<KuiklyRenderShadowProtocol>)shadow {
    _pendingShadow = shadow;
    if ([_contentView respondsToSelector:@selector(hrv_setShadow:)]) {
        [_contentView hrv_setShadow:shadow];
    }
}

- (void)hrv_insertSubview:(UIView *)subView atIndex:(NSInteger)index {
    if ([_contentView respondsToSelector:@selector(hrv_insertSubview:atIndex:)]) {
        [_contentView hrv_insertSubview:subView atIndex:index];
    } else if (_contentView) {
        [_contentView insertSubview:subView atIndex:index];
    } else {
        [super hrv_insertSubview:subView atIndex:index];
    }
}

- (void)hrv_prepareForeReuse {
    if ([_contentView respondsToSelector:@selector(hrv_prepareForeReuse)]) {
        [_contentView hrv_prepareForeReuse];
    }
    if ([_contentView respondsToSelector:@selector(hrv_removeFromSuperview)]) {
        [_contentView hrv_removeFromSuperview];
    } else {
        [_contentView removeFromSuperview];
    }
    _contentView = nil;
    _pendingShadow = nil;
    [_pendingProps removeAllObjects];
    if ([super respondsToSelector:@selector(hrv_prepareForeReuse)]) {
        [super hrv_prepareForeReuse];
    }
}

- (void)hrv_removeFromSuperview {
    if ([_contentView respondsToSelector:@selector(hrv_prepareForeReuse)]) {
        [_contentView hrv_prepareForeReuse];
    }
    if ([_contentView respondsToSelector:@selector(hrv_removeFromSuperview)]) {
        [_contentView hrv_removeFromSuperview];
    } else {
        [_contentView removeFromSuperview];
    }
    _contentView = nil;
    _pendingShadow = nil;
    [_pendingProps removeAllObjects];
    [super hrv_removeFromSuperview];
}

@end
