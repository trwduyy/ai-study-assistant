import React from "react";
import { cn } from "../../lib/utils";

export interface PageHeaderProps {
    title: string;
    description?: string;
    actions?: React.ReactNode;
    badge?: React.ReactNode;
    className?: string;
}

export const PageHeader: React.FC<PageHeaderProps> = ({
    title,
    description,
    actions,
    badge,
    className
}) => {
    return (
        <div
            className={cn(
                "mb-6 flex flex-col gap-4 border-b border-border pb-4 lg:flex-row lg:items-center lg:justify-between",
                className
            )}
        >
            <div className="min-w-0 flex-1">
                <div className="flex flex-wrap items-center gap-2.5">
                    <h1 className="text-2xl font-bold tracking-tight text-foreground">
                        {title}
                    </h1>
                    {badge}
                </div>
                {description && (
                    <p className="mt-1 text-sm text-muted-foreground">
                        {description}
                    </p>
                )}
            </div>

            {actions && (
                <div className="flex shrink-0 flex-wrap items-center gap-2 lg:justify-end">
                    {actions}
                </div>
            )}
        </div>
    );
};

export default PageHeader;
