/*
 * A2UI ohosApp entry - NAPI type declarations for libkuikly_entry.so
 */
export const initKuikly: () => number;
export const a2uiRegisterCustomFunction: (name: string, spec: string) => void;
export const a2uiUnregisterCustomFunction: (nameOrBindingJson: string) => void;
export const a2uiRegisterCatalogView: (bindingJson: string) => void;
export const a2uiUnregisterCatalogView: (bindingJson: string) => void;
